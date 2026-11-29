package com.example.smmbot;
import com.fasterxml.jackson.databind.JsonNode;import java.util.concurrent.*;
public class Main {
 public static void main(String[] args)throws Exception{
  Database.init();System.out.println("Telegram SMM Java bot started.");
  ScheduledExecutorService scheduler=Executors.newSingleThreadScheduledExecutor();
  scheduler.scheduleAtFixedRate(Automation::statuses,Config.STATUS_INTERVAL,Config.STATUS_INTERVAL,TimeUnit.SECONDS);
  long offset=0;
  while(true)try{JsonNode list=HttpApi.updates(offset);for(JsonNode u:list){offset=u.path("update_id").asLong()+1;if(u.has("channel_post"))Automation.post(u.path("channel_post"));if(u.has("message"))Commands.handle(u.path("message"));}}
  catch(Exception e){System.err.println("Polling error: "+e.getMessage());Thread.sleep(3000);}
 }
}
