package com.maillite.server;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class UserStore {

    private static final Path FILE = Path.of("data/users.txt");
    private static final Map<String, String> users = new HashMap<>();

    static {
        load();
    }

    // تحميل المستخدمين
    private static void load() {
        try {
            if (!Files.exists(FILE)) return;

            for (String line : Files.readAllLines(FILE)) {
                if (line.isEmpty()) continue;
                if (!line.contains(":")) continue;
                String[] parts = line.split(":", 2);
                users.put(parts[0].trim(), parts[1].trim());
            }

        } catch (Exception ex) {
            ServerLog.error("UserStore.load", ex.toString());
        }
    }

    // حفظ المستخدمين
    private static void save() {
        try (BufferedWriter bw = Files.newBufferedWriter(FILE)) {
            for (var e : users.entrySet()) {
                bw.write(e.getKey() + ":" + e.getValue());
                bw.newLine();
            }
        } catch (Exception ex) {
            ServerLog.error("UserStore.save", ex.toString());
        }
    }

    // إضافة مستخدم
    public static boolean addUser(String username, String pass) {
        if (users.containsKey(username)) return false;
        users.put(username, pass);
        save();
        return true;
    }

    // حذف مستخدم
    public static boolean removeUser(String username) {
        if (!users.containsKey(username)) return false;
        users.remove(username);
        save();
        return true;
    }

    // فحص مستخدم
    public static boolean checkUser(String username, String pass) {
        return pass.equals(users.get(username));
    }

    // إرجاع نسخة من المستخدمين (لـ listusers)
    public static Map<String, String> snapshot() {
        return new HashMap<>(users);
    }
}
