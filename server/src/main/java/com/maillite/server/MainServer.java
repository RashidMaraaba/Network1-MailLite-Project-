package com.maillite.server;

import java.net.InetSocketAddress;
import java.nio.channels.*;
import java.nio.file.Path;

public class MainServer {

    public static MailStore store;

    public static void main(String[] args) throws Exception {

        store = new MailStore(Path.of("data"));

        ServerSocketChannel srv = ServerSocketChannel.open();
        srv.bind(new InetSocketAddress(2525));
        srv.configureBlocking(false);

        Selector sel = Selector.open();
        srv.register(sel, SelectionKey.OP_ACCEPT);

        System.out.println("MailLite Server started on port 2525...");
        System.out.println("Waiting for clients...");

        javax.swing.SwingUtilities.invokeLater(() -> {
            new AdminConsoleGUI().setVisible(true);
        });

        while (true) {
            sel.select();
            var it = sel.selectedKeys().iterator();
            while (it.hasNext()) {
                var key = it.next();
                it.remove();
                try {
                    if (key.isAcceptable())
                        accept(srv, sel);
                    if (key.isReadable())
                        TcpProtocolHandler.onReadable(key);
                    if (key.isWritable())
                        TcpProtocolHandler.onWritable(key);
                } catch (Exception e) {
                    ServerLog.error("SelectorLoop", e.toString());
                    try { key.channel().close(); } catch (Exception ignored) {}
                }
            }
        }
    }

    private static void accept(ServerSocketChannel srv, Selector sel) throws Exception {
        SocketChannel ch = srv.accept();
        ch.configureBlocking(false);
        SelectionKey key = ch.register(sel, SelectionKey.OP_READ);
        key.attach(new TcpProtocolHandler(ch));
    }
}
