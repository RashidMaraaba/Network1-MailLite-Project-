package com.maillite.server;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public class ServerLog {

    private static final Path FILE = Path.of("logs/server.log");

    private static synchronized void write(String type, String msg) {
        try {
            if (FILE.getParent() != null) {
                Files.createDirectories(FILE.getParent());
            }

            String line = System.currentTimeMillis() + " [" + type + "] " + msg + "\n";

            Files.writeString(FILE, line,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);

        } catch (Exception ignored) {}
    }

    // ===== BASIC LOG METHODS =====

    public static void info(String msg) {
        write("INFO", msg);
    }

    public static void error(String msg) {
        write("ERROR", msg);
    }

    public static void error(String tag, String msg) {
        write("ERROR", tag + ": " + msg);
    }

    public static void error(String tag, Exception ex) {
        write("ERROR", tag + ": " + ex);
    }

    // ===== AUTH LOGS =====

    public static void auth(String user, boolean ok) {
        write("AUTH", user + " => " + (ok ? "OK" : "FAIL"));
    }

    public static void auth(String user, String host, boolean ok) {
        write("AUTH", user + "@" + host + " => " + (ok ? "OK" : "FAIL"));
    }

    // ===== LIST LOGS =====

    public static void listCount(String user, int count) {
        write("LIST", "user=" + user + " count=" + count);
    }

    public static void listCount(String user, int count, boolean unreadOnly) {
        write("LIST", "user=" + user +
                " count=" + count +
                " unreadOnly=" + unreadOnly);
    }
}
