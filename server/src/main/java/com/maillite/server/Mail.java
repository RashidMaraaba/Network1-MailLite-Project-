package com.maillite.server;

import java.util.*;

public class Mail {
    public long id;
    public String from;
    public List<String> toList;
    public String subj;
    public String body;
    public long timestamp;
    public boolean unread = true;

    public Mail(long id, String from, String to, String subj, String body, long ts) {
        this.id = id;
        this.from = from;
        this.toList = Arrays.asList(to.split(","));
        this.subj = subj;
        this.body = body;
        this.timestamp = ts;
    }
}
