package com.maillite.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

public class WhoPoller {
    public static class UserRow {
        public final String user, status, ip; public final long since;
        public UserRow(String u, String s, String i, long t){ user=u; status=s; ip=i; since=t; }
    }

    private final MailClientAPI api;
    private final ScheduledExecutorService ses = Executors.newSingleThreadScheduledExecutor();
    private volatile List<UserRow> snapshot = List.of();
    private final Runnable onUpdate;

    public WhoPoller(MailClientAPI api, Runnable onUpdate) {
        this.api = api; this.onUpdate = onUpdate;
    }

    public void start() { ses.scheduleAtFixedRate(this::tick, 0, 10, TimeUnit.SECONDS); }

    private void tick() {
        try {
            List<String> rows = api.who();
            List<UserRow> list = new ArrayList<>();
            for (String r : rows) {
                String[] t = r.split(" ");
                if (t.length >= 4) list.add(new UserRow(t[0], t[1], t[2], Long.parseLong(t[3])));
            }
            snapshot = list;
            if (onUpdate != null) onUpdate.run();
        } catch (IOException ignored) { }
    }

    public List<UserRow> getSnapshot(){ return snapshot; }
    public void shutdown(){ ses.shutdownNow(); }
}
