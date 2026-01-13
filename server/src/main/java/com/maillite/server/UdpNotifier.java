package com.maillite.server;

import java.net.*;

public class UdpNotifier {

    public static void notifyUser(String user, int port, String msg) {
        try {
            DatagramSocket ds = new DatagramSocket();
            byte[] data = msg.getBytes();
            DatagramPacket dp = new DatagramPacket(data, data.length,
                    InetAddress.getByName("127.0.0.1"), port);
            ds.send(dp);
            ds.close();
        } catch (Exception ignored) {}
    }
}
