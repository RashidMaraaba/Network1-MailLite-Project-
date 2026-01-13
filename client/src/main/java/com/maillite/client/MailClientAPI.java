package com.maillite.client;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

public class MailClientAPI implements Closeable {
    private final Socket sock;
    private final BufferedReader in;
    private final BufferedWriter out;

    public MailClientAPI(String host, int port) throws IOException {
        this.sock = new Socket();
        // مهلة اتصال 5 ثواني
        this.sock.connect(new InetSocketAddress(host, port), 5000);
        // مهلة قراءة 8 ثواني
        this.sock.setSoTimeout(8000);

        this.in  = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.US_ASCII));
        this.out = new BufferedWriter(new OutputStreamWriter(sock.getOutputStream(), StandardCharsets.US_ASCII));

        // حاول اقرأ التحية… وإن ما إجت ضمن المهلة، كمّل عادي (بنرسل HELO بعد شوي)
        String greet = null;
        try {
            greet = in.readLine();
        } catch (SocketTimeoutException ste) {
            // نتجاهل ونكمل
        }
        if (greet != null && !greet.startsWith("250")) {
            throw new IOException("Bad greeting from server: " + greet);
        }
    }

    private void sendLine(String s) throws IOException {
        out.write(s);
        if (!s.endsWith("\n")) out.write("\n");
        out.flush();
    }

    public void helo(String username, int udpPort) throws IOException {
        if (udpPort > 0) sendLine("HELO " + username + " UDP:" + udpPort);
        else sendLine("HELO " + username);
        // نتوقع 250 READY بعد HELO
        String r = in.readLine();
        if (r == null || !r.startsWith("250")) {
            throw new IOException("HELO failed, got: " + r);
        }
    }

    public boolean auth(String user, String pass) throws IOException {
        sendLine("AUTH " + user + " " + pass);
        String r = in.readLine();
        return r != null && r.startsWith("235");
    }

    public void setStatus(String status) throws IOException {
        sendLine("SETSTAT " + status);
        in.readLine(); // 250 OK
    }

    public List<String> who() throws IOException {
        sendLine("WHO");
        List<String> rows = new ArrayList<>();
        String r;
        while ((r = in.readLine()) != null) {
            if (r.equals("212 END")) break;
            if (r.startsWith("212U ")) rows.add(r.substring(5).trim()); // "user status ip since"
        }
        return rows;
    }

    public List<String> list(boolean unreadOnly) throws IOException {
        sendLine("LIST " + (unreadOnly ? "UNREAD" : "ALL"));
        List<String> rows = new ArrayList<>();
        String r;
        while ((r = in.readLine()) != null) {
            if (r.equals("213 END")) break;
            if (r.startsWith("213 ")) rows.add(r.substring(4).trim()); // "<id> <from> <size> <ts>"
        }
        return rows;
    }

    public List<String> listSent() throws IOException {
        sendLine("LIST SENT");
        List<String> rows = new ArrayList<>();
        String r;
        while ((r = in.readLine()) != null) {
            if (r.equals("213 END")) break;
            if (r.startsWith("213 ")) rows.add(r.substring(4).trim());
        }
        return rows;
    }

    public List<String> listArchive() throws IOException {
        sendLine("LIST ARCHIVE");
        List<String> rows = new ArrayList<>();
        String r;
        while ((r = in.readLine()) != null) {
            if (r.equals("213 END")) break;
            if (r.startsWith("213 ")) rows.add(r.substring(4).trim());
        }
        return rows;
    }

    public Retrieved retr(long id) throws IOException {
        sendLine("RETR " + id);
        String r = in.readLine();
        if (r == null || r.startsWith("550")) return null;
        String headers = r; // 214 FROM:.. TO:.. SUBJ:..
        String lenLine = in.readLine(); // 214 BODYLEN n
        int n = Integer.parseInt(lenLine.split(" ")[2]);
        in.readLine(); // 214 BODY
        String body = in.readLine(); // body
        in.readLine(); // 214 END
        return new Retrieved(headers, n, body == null ? "" : body);
    }

    public boolean dele(long id) throws IOException {
        sendLine("DELE " + id);
        String r = in.readLine();
        return r != null && r.startsWith("250");
    }

    public boolean restore(long id) throws IOException {
        sendLine("RESTORE " + id);
        String r = in.readLine();
        return r != null && r.startsWith("250");
    }

    public Stat stat() throws IOException {
        sendLine("STAT");
        String r = in.readLine(); // 211 M:x S:y U:z
        String[] toks = r.split(" ");
        Stat s = new Stat();
        s.messages = Integer.parseInt(toks[1].split(":")[1]);
        s.storage  = Long.parseLong(toks[2].split(":")[1]);
        s.unread   = Integer.parseInt(toks[3].split(":")[1]);
        return s;
    }

    public long send(String from, List<String> to, String subj, String body) throws IOException {
        sendLine("SEND");
        in.readLine(); // 354 FROM? TO? SUBJECT? BODYLEN?
        String header = "FROM:" + from + " TO:" + String.join(",", to) + " SUBJ:" + subj + " BODYLEN:" + body.length();
        sendLine(header);
        in.readLine(); // 354 BODY
        sendLine(body);
        String ok = in.readLine(); // 250 MSGID <id>
        String[] parts = ok.split(" ");
        return Long.parseLong(parts[2]);
    }

    public void pipeLog(Consumer<String> sink) { /* optional */ }

    @Override public void close() throws IOException { sock.close(); }

    public static class Retrieved {
        public final String headers;
        public final int bodyLen;
        public final String body;
        public Retrieved(String h, int l, String b){ headers=h; bodyLen=l; body=b; }
    }
    public static class Stat { public int messages; public long storage; public int unread; }
}