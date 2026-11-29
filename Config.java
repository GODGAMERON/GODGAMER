package com.example.smmbot;
public final class Config {
 public static final String TOKEN=req("BOT_TOKEN"), DB=req("DATABASE_URL");
 public static final long OWNER=Long.parseLong(req("OWNER_ID"));
 public static final int POLL=Integer.parseInt(env("POLL_SECONDS","25"));
 public static final int STATUS_INTERVAL=Integer.parseInt(env("STATUS_INTERVAL_SECONDS","60"));
 public static final String API="https://api.telegram.org/bot"+TOKEN+"/";
 static String req(String k){String v=System.getenv(k);if(v==null||v.isBlank())throw new IllegalStateException("Missing "+k);return v.trim();}
 static String env(String k,String d){String v=System.getenv(k);return v==null||v.isBlank()?d:v.trim();}
 private Config(){}
}
