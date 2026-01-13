package com.maillite.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class TcpProtocolHandler {

    enum State { AUTH_PENDING, READY, RECV_BODY }

    private final SocketChannel ch;
    private final ByteBuffer inBuf = ByteBuffer.allocate(1024 * 64);
    private final Queue<byte[]> outQ = new ArrayDeque<>();

    private State state = State.AUTH_PENDING;
    private String username = null;
    private int udpPort = -1;

    private int pendingBodyLen = 0;
    private final Map<String,String> pendingHeaders = new HashMap<>();

    public TcpProtocolHandler(SocketChannel ch) {
        this.ch = ch;
    }

    // ============================================================
    //  I/O HANDLERS
    // ============================================================

    public static void onReadable(SelectionKey key) throws IOException {
        TcpProtocolHandler ctx = (TcpProtocolHandler) key.attachment();
        if (ctx == null) return;

        int r = ctx.ch.read(ctx.inBuf);
        if (r == -1) { ctx.disconnect(); return; }

        ctx.inBuf.flip();
        while (ctx.tryConsumeLine()) {}
        ctx.inBuf.compact();

        if (!ctx.outQ.isEmpty())
            key.interestOps(SelectionKey.OP_READ | SelectionKey.OP_WRITE);
    }

    public static void onWritable(SelectionKey key) throws IOException {
        TcpProtocolHandler ctx = (TcpProtocolHandler) key.attachment();
        if (ctx == null) return;

        while (!ctx.outQ.isEmpty()) {
            byte[] data = ctx.outQ.peek();
            ctx.ch.write(ByteBuffer.wrap(data));
            ctx.outQ.poll();
        }

        key.interestOps(SelectionKey.OP_READ);
    }

    private boolean tryConsumeLine() throws IOException {
        inBuf.mark();
        int limit = inBuf.limit();

        for (int i = inBuf.position(); i < limit; i++) {
            if (inBuf.get(i) == (byte) '\n') {
                int len = i - inBuf.position() + 1;

                byte[] lineBytes = new byte[len];
                inBuf.get(lineBytes);

                String line = new String(lineBytes, StandardCharsets.US_ASCII).trim();

                if (state == State.RECV_BODY)
                    handleBodyLine(lineBytes);
                else
                    handleLine(line);

                return true;
            }
        }

        inBuf.reset();
        return false;
    }

    // ============================================================
    //  HANDLE BODY
    // ============================================================

    private void handleBodyLine(byte[] lineBytes) throws IOException {
        String s = new String(lineBytes, StandardCharsets.US_ASCII);

        if (s.length() >= pendingBodyLen) {

            Mail m = MainServer.store.createMessage(
                    pendingHeaders.getOrDefault("FROM", username),
                    pendingHeaders.getOrDefault("TO", ""),
                    pendingHeaders.getOrDefault("SUBJ", ""),
                    s.substring(0, pendingBodyLen)
            );

            for (String dest : m.toList) {
                MainServer.store.deliver(dest, m);

                Integer destUdp = RosterService.getUdpPort(dest);
                if (destUdp != null)
                    UdpNotifier.notifyUser(dest, destUdp, "NOTIFY NEWMAIL " + dest + " 1");
            }

            MainServer.store.saveSent(m.from, m);

            ServerLog.info("SEND: from=" + m.from + " to=" + String.join(",", m.toList) + " id=" + m.id + " size=" + (m.body == null ? 0 : m.body.length()));

            sendLine("250 MSGID " + m.id + "\n");

            state = State.READY;
            pendingBodyLen = 0;
            pendingHeaders.clear();

        } else {
            sendLine("451 BODYLEN SHORT\n");
            state = State.READY;
        }
    }

    // ============================================================
    //  HANDLE COMMAND LINE
    // ============================================================

    private void handleLine(String line) throws IOException {

        if (line.isEmpty()) return;

        String[] parts = line.split(" ", 2);
        String cmd = parts[0].toUpperCase(Locale.ROOT);
        String rest = parts.length > 1 ? parts[1] : "";

        switch (cmd) {

            case "HELO" -> {
                String[] toks = rest.split(" ");
                if (toks.length >= 1) username = toks[0];

                for (String t : toks)
                    if (t.startsWith("UDP:"))
                        udpPort = Integer.parseInt(t.substring(4));

                sendLine("250 READY\n");
            }

            case "AUTH" -> {
                String[] toks = rest.split(" ");
                if (toks.length < 2) { sendLine("530 AUTH PARAMS\n"); break; }

                String user = toks[0];
                String pass = toks[1];

                boolean ok = UserStore.checkUser(user, pass);

                var addr = (InetSocketAddress) ch.getRemoteAddress();
                ServerLog.auth(user, addr.getHostName(), ok);

                if (ok) {
                    username = user;
                    state = State.READY;

                    RosterService.setOnline(user, addr.getAddress().getHostAddress());
                    if (udpPort > 0) RosterService.setUdpPort(user, udpPort);

                    sendLine("235 OK\n");
                } else {
                    sendLine("535 FAIL\n");
                }
            }

            case "SETSTAT" -> {
                RosterService.setStatus(username, rest.trim());
                sendLine("250 OK\n");
            }

            case "WHO" -> {
                var users = RosterService.snapshot();
                sendLine("212 " + users.size() + "\n");
                for (var u : users) {
                    sendLine("212U " + u.username + " " + u.status + " " + u.ip + " " + u.lastSeen + "\n");
                }
                sendLine("212 END\n");
            }

            case "LIST" -> {
                String arg = rest.trim().toUpperCase(Locale.ROOT);
                boolean unreadOnly = arg.equals("UNREAD");
                boolean listSent = arg.equals("SENT");
                boolean listArchive = arg.equals("ARCHIVE");

                List<Mail> msgs;

                if (listSent) msgs = MainServer.store.listSent(username);
                else if (listArchive) msgs = MainServer.store.listArchive(username);
                else msgs = MainServer.store.listInbox(username);

                int count = 0;

                for (Mail m : msgs) {
                    if (unreadOnly && !m.unread) continue;

                    sendLine("213 " + m.id + " " + m.from + " "
                            + (m.body == null ? 0 : m.body.length())
                            + " " + m.timestamp + "\n");

                    count++;
                }

                ServerLog.listCount(username, count, unreadOnly);

                sendLine("213 END\n");
            }

            case "RETR" -> {
                try {
                    long id = Long.parseLong(rest.trim());
                    Mail m = MainServer.store.get(username, id);

                    if (m == null) { sendLine("550 NOTFOUND\n"); break; }

                    ServerLog.info("RETR: user=" + username + " id=" + id);

                    sendLine("214 FROM:" + m.from
                            + " TO:" + String.join(",", m.toList)
                            + " SUBJ:" + m.subj + "\n");

                    sendLine("214 BODYLEN " + (m.body == null ? 0 : m.body.length()) + "\n");
                    sendLine("214 BODY\n");
                    sendLine((m.body == null ? "" : m.body) + "\n");
                    sendLine("214 END\n");

                    m.unread = false;
                    MainServer.store.touch(username);

                } catch (Exception e) {
                    sendLine("501 BADID\n");
                }
            }

            case "SEND" -> {
                sendLine("354 FROM? TO? SUBJECT? BODYLEN?\n");
            }

            case "DELE" -> {
                try {
                    long id = Long.parseLong(rest.trim());
                    if (MainServer.store.archiveMsg(username, id)) {
                        ServerLog.info("DELE: user=" + username + " id=" + id);
                        sendLine("250 OK\n");
                    }
                    else
                        sendLine("550 NOTFOUND\n");
                } catch (Exception e) {
                    sendLine("501 BADID\n");
                }
            }

            case "RESTORE" -> {
                try {
                    long id = Long.parseLong(rest.trim());
                    if (MainServer.store.restore(username, id)) {
                        ServerLog.info("RESTORE: user=" + username + " id=" + id);
                        sendLine("250 OK\n");
                    }
                    else
                        sendLine("550 NOTFOUND\n");
                } catch (Exception e) {
                    sendLine("501 BADID\n");
                }
            }

            case "STAT" -> {
                try {
                    var inbox = MainServer.store.listInbox(username);
                    int unread = 0;
                    long totalSize = 0;
                    for (var m : inbox) {
                        if (m.unread) unread++;
                        if (m.body != null) totalSize += m.body.length();
                    }
                    int onlineCount = RosterService.snapshot().size();
                    sendLine("211 M:" + inbox.size() + " S:" + totalSize + " U:" + unread + " O:" + onlineCount + "\n");
                } catch (Exception e) {
                    sendLine("550 ERROR\n");
                }
            }

            case "QUIT" -> {
                sendLine("221 BYE\n");
                disconnect();
            }

            default -> {
                if (cmd.contains(":")) {
                    var kvs = Protocol.parseKeyVals(line);
                    pendingHeaders.putAll(kvs);

                    try { pendingBodyLen = Integer.parseInt(kvs.getOrDefault("BODYLEN", "0")); }
                    catch (Exception ignored) {}

                    sendLine("354 BODY\n");
                    state = State.RECV_BODY;

                } else sendLine("500 UNKNOWN\n");
            }
        }
    }

    private void disconnect() throws IOException {
        if (username != null)
            RosterService.setOffline(username);
        ch.close();
    }

    private void sendLine(String s) throws IOException {
        outQ.add(s.getBytes(StandardCharsets.US_ASCII));
        ch.write(ByteBuffer.wrap(new byte[0]));
    }
}