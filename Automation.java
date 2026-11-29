package com.example.smmbot;
import com.fasterxml.jackson.databind.JsonNode;import java.sql.*;import java.util.*;
public final class Automation {
 public static void post(JsonNode msg){
  try{
   long tid=msg.path("chat").path("id").asLong(),mid=msg.path("message_id").asLong();
   String user=msg.path("chat").path("username").asText("");String link=user.isBlank()?"https://t.me/c/"+Long.toString(Math.abs(tid)-1000000000000L)+"/"+mid:"https://t.me/"+user+"/"+mid;
   long cid,pid;
   try(Connection c=Database.open();PreparedStatement p=c.prepareStatement("SELECT id FROM channels WHERE channel_id=? AND is_active=TRUE AND automation_enabled=TRUE")){p.setLong(1,tid);try(ResultSet r=p.executeQuery()){if(!r.next())return;cid=r.getLong(1);}}
   try(Connection c=Database.open();PreparedStatement p=c.prepareStatement("INSERT INTO posts(channel_id,message_id,post_url) VALUES(?,?,?) ON CONFLICT DO NOTHING RETURNING id")){p.setLong(1,cid);p.setLong(2,mid);p.setString(3,link);try(ResultSet r=p.executeQuery()){if(!r.next())return;pid=r.getLong(1);}}
   String sql="SELECT cs.id csid,cs.quantity,s.service_id,s.panel_id,p.api_url,p.api_key FROM channel_services cs JOIN services s ON s.id=cs.service_id JOIN panels p ON p.id=s.panel_id WHERE cs.channel_id=? AND cs.is_active AND s.is_active AND p.is_active";
   try(Connection c=Database.open();PreparedStatement p=c.prepareStatement(sql)){p.setLong(1,cid);try(ResultSet r=p.executeQuery()){while(r.next()){
    long cs=r.getLong("csid"),qty=r.getLong("quantity"),panel=r.getLong("panel_id"),oid;
    try(PreparedStatement z=c.prepareStatement("INSERT INTO orders(post_id,channel_service_id,panel_id,quantity,link,status) VALUES(?,?,?,?,?,'queued') ON CONFLICT DO NOTHING RETURNING id")){z.setLong(1,pid);z.setLong(2,cs);z.setLong(3,panel);z.setLong(4,qty);z.setString(5,link);try(ResultSet rr=z.executeQuery()){if(!rr.next())continue;oid=rr.getLong(1);}}
    try{JsonNode res=HttpApi.smm(r.getString("api_url"),r.getString("api_key"),Map.of("action","add","service",r.getString("service_id"),"link",link,"quantity",Long.toString(qty)));String remote=res.path("order").asText("");set(oid,remote,remote.isBlank()?"failed":"pending",remote.isBlank()?res.toString():null);}
    catch(Exception ex){set(oid,null,"failed",ex.getMessage());}
   }}}
  }catch(Exception e){System.err.println("Post processing: "+e.getMessage());}
 }
 static void set(long id,String remote,String status,String error)throws SQLException{try(Connection c=Database.open();PreparedStatement p=c.prepareStatement("UPDATE orders SET remote_order_id=?,status=?,error=?,updated_at=NOW() WHERE id=?")){p.setString(1,remote);p.setString(2,status);p.setString(3,error);p.setLong(4,id);p.executeUpdate();}}
 public static void statuses(){
  String sql="SELECT o.id,o.remote_order_id,p.api_url,p.api_key FROM orders o JOIN panels p ON p.id=o.panel_id WHERE o.status IN ('pending','processing','partial','in_progress') AND o.remote_order_id IS NOT NULL AND p.is_active ORDER BY o.id LIMIT 100";
  try(Connection c=Database.open();Statement s=c.createStatement();ResultSet r=s.executeQuery(sql)){while(r.next())try{JsonNode n=HttpApi.smm(r.getString("api_url"),r.getString("api_key"),Map.of("action","status","order",r.getString("remote_order_id")));String raw=n.path("status").asText("processing").toLowerCase();String st=switch(raw){case "completed","complete"->"completed";case "partial"->"partial";case "canceled","cancelled"->"canceled";case "pending","in queue"->"pending";default->"processing";};try(Connection c2=Database.open();PreparedStatement p=c2.prepareStatement("UPDATE orders SET status=?,updated_at=NOW() WHERE id=?")){p.setString(1,st);p.setLong(2,r.getLong("id"));p.executeUpdate();}}catch(Exception e){System.err.println("Status: "+e.getMessage());}}
  catch(Exception e){System.err.println("Scheduler: "+e.getMessage());}
 }
 private Automation(){}
}
