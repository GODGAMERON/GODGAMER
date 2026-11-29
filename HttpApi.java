package com.example.smmbot;
import com.fasterxml.jackson.databind.*;import com.fasterxml.jackson.databind.node.*;import java.net.*;import java.net.http.*;import java.nio.charset.StandardCharsets;import java.time.Duration;import java.util.*;
public final class HttpApi {
 static final ObjectMapper M=new ObjectMapper();static final HttpClient H=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
 static JsonNode tg(String method,ObjectNode body)throws Exception{HttpRequest q=HttpRequest.newBuilder(URI.create(Config.API+method)).timeout(Duration.ofSeconds(70)).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();JsonNode n=M.readTree(H.send(q,HttpResponse.BodyHandlers.ofString()).body());if(!n.path("ok").asBoolean())throw new RuntimeException(n.path("description").asText());return n.path("result");}
 static void send(long chat,String msg){try{tg("sendMessage",M.createObjectNode().put("chat_id",chat).put("text",msg));}catch(Exception e){System.err.println(e.getMessage());}}
 static JsonNode smm(String url,String key,Map<String,String> params)throws Exception{Map<String,String>x=new LinkedHashMap<>();x.put("key",key);x.putAll(params);StringJoiner j=new StringJoiner("&");x.forEach((k,v)->j.add(URLEncoder.encode(k,StandardCharsets.UTF_8)+"="+URLEncoder.encode(v,StandardCharsets.UTF_8)));HttpRequest q=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(45)).header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(j.toString())).build();return M.readTree(H.send(q,HttpResponse.BodyHandlers.ofString()).body());}
 static JsonNode updates(long offset)throws Exception{return tg("getUpdates",M.createObjectNode().put("offset",offset).put("timeout",Config.POLL).set("allowed_updates",M.createArrayNode().add("message").add("channel_post")));}
 private HttpApi(){}
}
