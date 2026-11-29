package com.example.smmbot;
import java.sql.*;import java.util.*;
public final class Database {
 public static Connection open() throws SQLException {
  String u=Config.DB;
  if(u.startsWith("postgres://"))u="jdbc:postgresql://"+u.substring(11);
  else if(u.startsWith("postgresql://"))u="jdbc:"+u;
  return DriverManager.getConnection(u);
 }
 public static void init() throws SQLException {
  String[] ddl={
   "CREATE TABLE IF NOT EXISTS admins(user_id BIGINT PRIMARY KEY,username TEXT,added_at TIMESTAMPTZ DEFAULT NOW())",
   "CREATE TABLE IF NOT EXISTS admin_permissions(user_id BIGINT,permission TEXT,PRIMARY KEY(user_id,permission))",
   "CREATE TABLE IF NOT EXISTS panels(id BIGSERIAL PRIMARY KEY,name TEXT UNIQUE,api_url TEXT,api_key TEXT,is_active BOOLEAN DEFAULT TRUE)",
   "CREATE TABLE IF NOT EXISTS services(id BIGSERIAL PRIMARY KEY,panel_id BIGINT REFERENCES panels(id) ON DELETE CASCADE,service_id TEXT,name TEXT,category TEXT,is_active BOOLEAN DEFAULT TRUE,UNIQUE(panel_id,service_id))",
   "CREATE TABLE IF NOT EXISTS channels(id BIGSERIAL PRIMARY KEY,channel_id BIGINT UNIQUE,channel_username TEXT UNIQUE,channel_title TEXT,channel_type TEXT DEFAULT 'public',is_active BOOLEAN DEFAULT TRUE,automation_enabled BOOLEAN DEFAULT TRUE,added_by BIGINT,created_at TIMESTAMPTZ DEFAULT NOW())",
   "CREATE TABLE IF NOT EXISTS channel_services(id BIGSERIAL PRIMARY KEY,channel_id BIGINT REFERENCES channels(id) ON DELETE CASCADE,service_id BIGINT REFERENCES services(id),quantity BIGINT CHECK(quantity>0),is_active BOOLEAN DEFAULT TRUE,UNIQUE(channel_id,service_id))",
   "CREATE TABLE IF NOT EXISTS posts(id BIGSERIAL PRIMARY KEY,channel_id BIGINT REFERENCES channels(id) ON DELETE CASCADE,message_id BIGINT,post_url TEXT,created_at TIMESTAMPTZ DEFAULT NOW(),UNIQUE(channel_id,message_id))",
   "CREATE TABLE IF NOT EXISTS orders(id BIGSERIAL PRIMARY KEY,post_id BIGINT REFERENCES posts(id) ON DELETE CASCADE,channel_service_id BIGINT REFERENCES channel_services(id),panel_id BIGINT REFERENCES panels(id),remote_order_id TEXT,status TEXT DEFAULT 'queued',quantity BIGINT,link TEXT,error TEXT,created_at TIMESTAMPTZ DEFAULT NOW(),updated_at TIMESTAMPTZ DEFAULT NOW(),UNIQUE(post_id,channel_service_id))",
   "CREATE TABLE IF NOT EXISTS quantity_events(id BIGSERIAL PRIMARY KEY,channel_id BIGINT,channel_service_id BIGINT,event_type TEXT,quantity BIGINT,details TEXT,created_at TIMESTAMPTZ DEFAULT NOW())",
   "CREATE INDEX IF NOT EXISTS idx_orders_status ON orders(status)","CREATE INDEX IF NOT EXISTS idx_posts_created ON posts(created_at)"
  };
  try(Connection c=open();Statement s=c.createStatement()){for(String q:ddl)s.execute(q);}
 }
 public static boolean owner(long id){return id==Config.OWNER;}
 public static boolean admin(long id)throws SQLException{if(owner(id))return true;try(Connection c=open();PreparedStatement p=c.prepareStatement("SELECT 1 FROM admins WHERE user_id=?")){p.setLong(1,id);try(ResultSet r=p.executeQuery()){return r.next();}}}
 public static boolean allowed(long id,String perm)throws SQLException{
  if(owner(id))return true;if(perm.equals("admin_management")||!admin(id))return false;
  try(Connection c=open();PreparedStatement p=c.prepareStatement("SELECT 1 FROM admin_permissions WHERE user_id=? AND permission=?")){p.setLong(1,id);p.setString(2,perm);try(ResultSet r=p.executeQuery()){return r.next();}}
 }
 public static void addAdmin(long id)throws SQLException{try(Connection c=open();PreparedStatement p=c.prepareStatement("INSERT INTO admins(user_id) VALUES(?) ON CONFLICT DO NOTHING")){p.setLong(1,id);p.executeUpdate();}}
 public static void removeAdmin(long id)throws SQLException{try(Connection c=open()){for(String q:List.of("DELETE FROM admin_permissions WHERE user_id=?","DELETE FROM admins WHERE user_id=?"))try(PreparedStatement p=c.prepareStatement(q)){p.setLong(1,id);p.executeUpdate();}}}
 public static void permission(long id,String perm,boolean on)throws SQLException{String q=on?"INSERT INTO admin_permissions(user_id,permission) VALUES(?,?) ON CONFLICT DO NOTHING":"DELETE FROM admin_permissions WHERE user_id=? AND permission=?";try(Connection c=open();PreparedStatement p=c.prepareStatement(q)){p.setLong(1,id);p.setString(2,perm);p.executeUpdate();}}
 public static long panel(String name,String url,String key)throws SQLException{try(Connection c=open();PreparedStatement p=c.prepareStatement("INSERT INTO panels(name,api_url,api_key) VALUES(?,?,?) ON CONFLICT(name) DO UPDATE SET api_url=EXCLUDED.api_url,api_key=EXCLUDED.api_key,is_active=TRUE RETURNING id")){p.setString(1,name);p.setString(2,url);p.setString(3,key);try(ResultSet r=p.executeQuery()){r.next();return r.getLong(1);}}}
 public static void saveService(long panel,String sid,String name,String cat)throws SQLException{try(Connection c=open();PreparedStatement p=c.prepareStatement("INSERT INTO services(panel_id,service_id,name,category) VALUES(?,?,?,?) ON CONFLICT(panel_id,service_id) DO UPDATE SET name=EXCLUDED.name,category=EXCLUDED.category,is_active=TRUE")){p.setLong(1,panel);p.setString(2,sid);p.setString(3,name);p.setString(4,cat);p.executeUpdate();}}
 public static void assign(long ch,long service,long qty)throws SQLException{try(Connection c=open();PreparedStatement p=c.prepareStatement("INSERT INTO channel_services(channel_id,service_id,quantity) VALUES(?,?,?) ON CONFLICT(channel_id,service_id) DO UPDATE SET quantity=EXCLUDED.quantity,is_active=TRUE")){p.setLong(1,ch);p.setLong(2,service);p.setLong(3,qty);p.executeUpdate();}}
 public static List<String> query(String sql)throws SQLException{List<String> out=new ArrayList<>();try(Connection c=open();Statement s=c.createStatement();ResultSet r=s.executeQuery(sql)){ResultSetMetaData m=r.getMetaData();while(r.next()){StringJoiner j=new StringJoiner(" | ");for(int i=1;i<=m.getColumnCount();i++)j.add(m.getColumnLabel(i)+"="+Objects.toString(r.getObject(i),""));out.add(j.toString());}}return out;}
 private Database(){}
}
