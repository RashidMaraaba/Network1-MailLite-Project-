package com.maillite.server;

import java.util.Map;

public class AdminConsole implements Runnable {

    @Override
    public void run() {
        try {
            java.util.Scanner sc = new java.util.Scanner(System.in);

            while (true) {
                System.out.print("admin> ");
                String line = sc.nextLine().trim();
                if (line.isEmpty()) continue;

                String[] t = line.split("\\s+");
                String cmd = t[0].toLowerCase();

                switch (cmd) {

                    case "adduser" -> {
                        if (t.length < 3) {
                            System.out.println("Usage: adduser <username> <pass>");
                            break;
                        }
                        boolean ok = UserStore.addUser(t[1], t[2]);
                        System.out.println(ok ? "OK" : "ERR duplicate username");
                    }

                    case "deluser" -> {
                        if (t.length < 2) {
                            System.out.println("Usage: deluser <username>");
                            break;
                        }
                        boolean ok = UserStore.removeUser(t[1]);
                        System.out.println(ok ? "OK" : "ERR user not found");
                    }

                    case "listusers" -> {
                        for (Map.Entry<String, String> e : UserStore.snapshot().entrySet()) {
                            System.out.println(e.getKey());
                        }
                    }

                    case "help" -> {
                        System.out.println("Commands:");
                        System.out.println("  adduser <u> <p>");
                        System.out.println("  deluser <u>");
                        System.out.println("  listusers");
                        System.out.println("  help");
                    }

                    default -> System.out.println("Unknown command. Try 'help'.");
                }
            }

        } catch (Exception ex) {
            ServerLog.error("AdminConsole", ex.toString());
            System.out.println("ERR " + ex.getMessage());
        }
    }
}
