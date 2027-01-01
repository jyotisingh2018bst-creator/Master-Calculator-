package com.example;
import android.content.Context;
import android.content.res.AssetManager;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.*;
import com.google.firebase.storage.*;
import com.google.android.gms.tasks.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class CloudVault {
 static final long MAX_FILE=24L*1024*1024;
 static final String PACK="com.aistudio.calculatorvault.xyznmq";
 final FirebaseAuth auth;
 final FirebaseFirestore db;
 final FirebaseStorage storage;
 final String webClientId;
 CloudVault(Context context,String json)throws Exception{
  JSONObject root=new JSONObject(json),project=root.getJSONObject("project_info"),client=null;
  JSONArray list=root.getJSONArray("client");
  for(int i=0;i<list.length();i++){JSONObject c=list.getJSONObject(i);if(PACK.equals(c.getJSONObject("client_info").getJSONObject("android_client_info").getString("package_name"))){client=c;break;}}
  if(client==null)throw new IllegalArgumentException("JSON must belong to "+PACK);
  String id=null;JSONArray oauth=client.optJSONArray("oauth_client");
  if(oauth!=null)for(int i=0;i<oauth.length();i++){JSONObject o=oauth.getJSONObject(i); if(o.optInt("client_type")==3)id=o.getString("client_id");}
  if(id==null||id.isEmpty())throw new IllegalArgumentException("Enable Google sign-in, add signing SHA fingerprints and download a fresh google-services.json.");
  webClientId=id;
  String bucket=project.optString("storage_bucket","");
  FirebaseOptions.Builder builder=new FirebaseOptions.Builder().setApplicationId(client.getJSONObject("client_info").getString("mobilesdk_app_id")).setApiKey(client.getJSONArray("api_key").getJSONObject(0).getString("current_key")).setProjectId(project.getString("project_id")).setGcmSenderId(project.getString("project_number"));
  if(!bucket.isEmpty())builder.setStorageBucket(bucket);
  FirebaseOptions options=builder.build();
  FirebaseApp app;
  try{app=FirebaseApp.getInstance();if(!app.getOptions().getApplicationId().equals(options.getApplicationId()))throw new IllegalStateException("Restart the app after changing Firebase project.");}
  catch(IllegalStateException e){if(!FirebaseApp.getApps(context).isEmpty())throw e;app=FirebaseApp.initializeApp(context,options);}
  auth=FirebaseAuth.getInstance(app);db=FirebaseFirestore.getInstance(app);
  db.setFirestoreSettings(new FirebaseFirestoreSettings.Builder().setPersistenceEnabled(false).build());
  storage=bucket.isEmpty()||!root.optBoolean("use_cloud_storage",false)?null:FirebaseStorage.getInstance(app);if(storage!=null){storage.setMaxUploadRetryTimeMillis(90_000);storage.setMaxDownloadRetryTimeMillis(90_000);}
 }
 String uid(){FirebaseUser u=auth.getCurrentUser();if(u==null)throw new IllegalStateException("Sign in first");return u.getUid();}
 String aad(String id){return "master-calculator:v2:"+uid()+":"+id;}
 DocumentReference settings(){return db.collection("users").document(uid()).collection("privateVault").document("v2");}
 CollectionReference files(){return settings().collection("files");}
 CollectionReference albums(){return settings().collection("albums");}
 StorageReference storageFile(String id){if(storage==null)throw new IllegalStateException("Cloud Storage is not enabled.");return storage.getReference().child("vaultV2").child(uid()).child(id);}
 static final int CHUNK=512*1024;
 String backend(){return storage==null?"firestore":"storage";}
 static int chunkCount(int size){return (size+CHUNK-1)/CHUNK;}
 private String chunkId(int x){return String.format(Locale.US,"%04d",x);}
 void uploadChunks(DocumentReference doc,byte[] encrypted,java.util.function.IntConsumer progress)throws Exception{
  int count=chunkCount(encrypted.length);
  for(int i=0;i<count;){
   WriteBatch batch=db.batch();
   int end=Math.min(i+8,count);
   for(;i<end;i++){
    byte[] b=Arrays.copyOfRange(encrypted,i*CHUNK,Math.min(encrypted.length,(i+1)*CHUNK));
    batch.set(doc.collection("payload").document(chunkId(i)),map("data",Blob.fromBytes(b)));
   }
   waitFor(batch.commit());progress.accept(100*i/count);
  }
 }
 byte[] downloadChunks(String id,int count,int size)throws Exception{
  if(count<1||count>49||size<28||size>MAX_FILE+28||chunkCount(size)!=count)throw new IOException("Invalid backup size.");
  byte[] cipher=new byte[size];DocumentReference doc=files().document(id);
  for(int start=0;start<count;start+=8){
   ArrayList<Task<DocumentSnapshot>> tasks=new ArrayList<>();
   for(int j=start;j<Math.min(start+8,count);j++)tasks.add(doc.collection("payload").document(chunkId(j)).get(Source.SERVER));
   for(int j=0;j<tasks.size();j++){
    DocumentSnapshot snap=waitFor(tasks.get(j));Blob blob=snap.getBlob("data");
    if(blob==null)throw new IOException("Backup incomplete.");
    byte[] b=blob.toBytes();int offset=(start+j)*CHUNK,expected=Math.min(CHUNK,size-offset);
    if(b.length!=expected)throw new IOException("Invalid encrypted chunk.");
    System.arraycopy(b,0,cipher,offset,b.length);
   }
  }return cipher;
 }
 void removeChunks(DocumentReference doc)throws Exception{
  List<DocumentSnapshot> docs=waitFor(doc.collection("payload").get(Source.SERVER)).getDocuments();
  for(int i=0;i<docs.size();i+=100){WriteBatch batch=db.batch();for(int j=i;j<Math.min(i+100,docs.size());j++)batch.delete(docs.get(j).getReference());waitFor(batch.commit());}
 }
 static <T> T waitFor(Task<T> t)throws Exception{return Tasks.await(t,3,TimeUnit.MINUTES);}
 DocumentSnapshot loadSettings()throws Exception{return waitFor(settings().get(Source.SERVER));}
 void create(Map<String,Object> values)throws Exception{
  DocumentReference ref=settings();
  waitFor(db.runTransaction(t->{if(t.get(ref).exists())throw new FirebaseFirestoreException("Vault already exists. Reopen and unlock it.",FirebaseFirestoreException.Code.ALREADY_EXISTS);t.set(ref,values);return null;}));
 }
 void updateWrap(String oldWrapped,Map<String,Object> values)throws Exception{
  DocumentReference ref=settings();
  waitFor(db.runTransaction(t->{if(!Objects.equals(t.get(ref).getString("wrapped"),oldWrapped))throw new FirebaseFirestoreException("Vault password changed on another device. Reopen vault.",FirebaseFirestoreException.Code.ABORTED);t.update(ref,values);return null;}));
 }
 static byte[] read(InputStream stream,long maximum)throws IOException{
  if(stream==null)throw new IOException("Cannot open selected file.");
  try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[32768]; int n; long total=0; while((n=in.read(buf))!=-1){total+=n;if(total>maximum)throw new IOException("File exceeds "+(maximum/1024/1024)+" MB limit.");out.write(buf,0,n);}return out.toByteArray();}
 }
 static String str(byte[] data){return new String(data,StandardCharsets.UTF_8);}
 static byte[] bytes(String str){return str.getBytes(StandardCharsets.UTF_8);}
 static Map<String,Object> map(Object... values){Map<String,Object> m=new HashMap<>();for(int i=0;i<values.length;i+=2)m.put((String)values[i],values[i+1]);return m;}
}
