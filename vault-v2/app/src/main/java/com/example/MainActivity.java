package com.example;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.*;
import android.text.method.PasswordTransformationMethod;
import android.view.*;
import android.widget.*;
import com.google.android.gms.auth.api.signin.*;
import com.google.android.gms.common.api.ApiException;
import com.google.firebase.auth.*;
import com.google.firebase.firestore.*;
import com.google.firebase.storage.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
 static final int BG=0xff101114,PANEL=0xff202228,LINE=0xff34373f,TEXT=0xfff5f6f7,MUTED=0xffa1a6b0,LIME=0xffc2f46a;
 static final int CONFIG=10,GOOGLE=11,IMPORT=12,EXPORT=13;
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private final Handler handler=new Handler(Looper.getMainLooper());
 private CloudVault cloud;
 private GoogleSignInClient google;
 private byte[] master;
 private DocumentSnapshot settings;
 private volatile int epoch=0;
 private String screen="calc",expression="",formula="",filter="all",albumFilter="";
 private TextView display,formulaView,status;
 private LinearLayout root,content;
 private boolean external=false,busy=false;
 private List<Item> items=new ArrayList<>();
 private Map<String,String> albumNames=new LinkedHashMap<>();
 private Item exportItem;
 private File viewing;
 private VideoView player;
 private Dialog mediaDialog;
 private int failures=0;
 private long blockedUntil=0;
 private final Runnable timeout=()->{if(master!=null&&!external)lock();};
 private String configError="";
 interface Job<T>{T run()throws Exception;}
 interface Result<T>{void apply(T value);}
 static final class Item {
  String id,name,mime,album,thumb,backend;long size,date;int chunks,cipherBytes;boolean deleting;
  Item(DocumentSnapshot d,byte[] key,CloudVault c)throws Exception{
   id=d.getId();JSONObject meta=new JSONObject(CloudVault.str(VaultCrypto.open(key,VaultCrypto.un64(d.getString("meta")),c.aad("meta:"+id))));
   name=meta.getString("name");mime=meta.getString("mime");size=meta.getLong("size");date=meta.getLong("date");album=Objects.toString(d.getString("album"),"");
   thumb=d.getString("thumb");backend=Objects.toString(d.getString("backend"),"storage");chunks=d.getLong("chunks")==null?0:d.getLong("chunks").intValue();cipherBytes=d.getLong("cipherBytes")==null?0:d.getLong("cipherBytes").intValue();deleting=Boolean.TRUE.equals(d.getBoolean("deleting"));
  }
  boolean video(){return mime.startsWith("video/");}
 }
 @Override public void onCreate(Bundle b){
  super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  cleanPreview();loadConfig();calculator();
 }
 private void loadConfig(){
  try{
   String config=getPreferences(0).getString("firebaseConfig","");
   if(config.isEmpty()){try{config=CloudVault.str(CloudVault.read(getAssets().open("google-services.json"),1024*1024));}catch(IOException e){return;}}
   cloud=new CloudVault(this,config);configError="";
   google=GoogleSignIn.getClient(this,new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).requestEmail().requestIdToken(cloud.webClientId).build());
  }catch(Exception e){cloud=null;configError=reason(e);}
 }
 private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 private GradientDrawable bg(int color,int r){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(r));return d;}
 private TextView text(String s,float size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);t.setFontFeatureSettings("tnum");if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
 private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
 private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 private void add(LinearLayout parent,View child,int height){parent.addView(child,new LinearLayout.LayoutParams(-1,height<0?height:dp(height)));}
 private void gap(LinearLayout parent,int height){add(parent,new View(this),height);}
 private TextView button(String label,int color,int ink,Runnable action){TextView t=text(label,15,ink,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(10),dp(8),dp(10),dp(8));t.setBackground(bg(color,16));t.setClickable(true);t.setFocusable(true);t.setOnClickListener(v->action.run());return t;}
 private TextView barButton(String label,Runnable action){return button(label,PANEL,TEXT,action);}
 private void fullButton(String label,boolean accent,Runnable action){add(content,button(label,accent?LIME:PANEL,accent?BG:TEXT,action),50);gap(content,9);}
 private void page(String which,String title,String sub,boolean back){
  screen=which;root=column();root.setBackgroundColor(BG);root.setPadding(dp(20),dp(15),dp(20),dp(20));
  setContentView(root);
  LinearLayout top=row();TextView heading=text(title,25,TEXT,true);top.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
  if(back){TextView b=barButton("Lock",this::lock);top.addView(b,new LinearLayout.LayoutParams(dp(75),dp(40)));}
  add(root,top,48);if(sub!=null){TextView subtitle=text(sub,13,MUTED,false);add(root,subtitle,-2);}
  gap(root,12);status=text("",13,LIME,false);add(root,status,-2);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);content=column();scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
 }
 private void message(String s){if(status!=null)status.setText(s);Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 private String reason(Throwable e){Throwable t=e;while(t.getCause()!=null&&t.getCause()!=t)t=t.getCause();String m=t.getMessage();if(m==null||m.trim().isEmpty())m=t.getClass().getSimpleName();return m.length()>230?m.substring(0,230):m;}
 private <T> void job(String activity,Job<T> action,Result<T> success){
  if(busy){message("Please wait for the current operation.");return;}busy=true;int tag=epoch;if(status!=null)status.setText(activity);
  worker.execute(()->{try{T outcome=action.run();runOnUiThread(()->{busy=false;if(tag==epoch){if(status!=null)status.setText("");success.apply(outcome);}else if(outcome instanceof byte[])Arrays.fill((byte[])outcome,(byte)0);else if(outcome instanceof Object[] && ((Object[])outcome).length>0 && ((Object[])outcome)[0] instanceof byte[]) Arrays.fill((byte[])((Object[])outcome)[0],(byte)0);});}catch(Exception e){runOnUiThread(()->{busy=false;if(tag==epoch)message(reason(e));});}});
 }
 private void calculator(){
  screen="calc";root=column();root.setBackgroundColor(BG);root.setPadding(dp(16),dp(10),dp(16),dp(18));setContentView(root);status=null;
  LinearLayout header=row();TextView name=text("Calculator",21,TEXT,true);header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
  TextView menu=barButton("⋮",()->{PopupMenu m=new PopupMenu(this,name);m.getMenu().add("About");m.getMenu().add("Private space");m.setOnMenuItemClickListener(i->{if(i.getTitle().equals("Private space"))access();else new AlertDialog.Builder(this).setTitle("Calculator").setMessage("Master Calculator • 1.1.0").setPositiveButton("OK",null).show();return true;});m.show();});header.addView(menu,new LinearLayout.LayoutParams(dp(48),dp(42)));add(root,header,45);
  LinearLayout result=column();result.setGravity(Gravity.BOTTOM|Gravity.RIGHT);result.setPadding(dp(10),dp(12),dp(10),dp(24));formulaView=text(formula,22,MUTED,false);formulaView.setGravity(Gravity.RIGHT);add(result,formulaView,-2);display=text(expression.isEmpty()?"0":expression,50,TEXT,true);display.setGravity(Gravity.RIGHT);display.setMaxLines(2);display.setAutoSizeTextTypeUniformWithConfiguration(20,58,1,android.util.TypedValue.COMPLEX_UNIT_SP);add(result,display,100);root.addView(result,new LinearLayout.LayoutParams(-1,0,1));
  String[][] keys={{"AC","⌫","%","÷"},{"7","8","9","×"},{"4","5","6","−"},{"1","2","3","+"},{"±","0",".","="}};
  for(String[] line:keys){LinearLayout r=row();for(String key:line){boolean op="+−×÷=".contains(key);int color=key.equals("=")?LIME:op?0xff303b28:PANEL;int ink=key.equals("=")?BG:op?LIME:TEXT;TextView t=button(key,color,ink,()->calcKey(key));t.setTextSize(28);if(key.equals("="))t.setOnLongClickListener(v->{access();return true;});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(dp(4),dp(3),dp(4),dp(3));r.addView(t,lp);}add(root,r,64);}
 }
 private void calcKey(String key){
  if(key.equals("AC")){expression="";formula="";}else if(key.equals("⌫")){if(!expression.isEmpty())expression=expression.substring(0,expression.length()-1);}else if(key.equals("=")){
   String pinSalt=getPreferences(0).getString("shortcutSalt",""),hash=getPreferences(0).getString("shortcutHash","");
   if(expression.matches("[0-9]{6,12}")&&!pinSalt.isEmpty()&&!hash.isEmpty()){
    String candidate=expression;expression="";display.setText("0");
    job("",()->VaultCrypto.same(hash,VaultCrypto.pinHash(candidate,VaultCrypto.un64(pinSalt))),ok->{if(ok)access();else{expression=candidate;display.setText(candidate);}});return;
   }
   try{String old=expression;expression=Calculator.calculate(expression);formula=old+" =";}catch(Exception e){formula="Invalid calculation";expression="";}
  }else if(key.equals("±")){if(expression.startsWith("−"))expression=expression.substring(1);else expression="−"+expression;}
  else if(expression.length()<96)expression+=key;
  display.setText(expression.isEmpty()?"0":expression);formulaView.setText(formula);
 }
 private void access(){
  if(busy){message("Please wait.");return;}expression="";formula="";
  if(cloud==null){configPage();return;}
  if(cloud.auth.getCurrentUser()==null){login();return;}
  job("Checking cloud vault…",()->cloud.loadSettings(),s->{settings=s;if(!s.exists())setup(false);else if(!"2".equals(Objects.toString(s.get("version"),"")))message("Unsupported vault format.");else unlock(false);});
 }
 private void configPage(){
  page("config","Cloud connection","One-time Firebase setup",false);
  add(content,text("Connect your Firebase project to enable Gmail login and encrypted cloud backup. No photos are uploaded until the connection is configured.",16,TEXT,false),-2);gap(content,18);
  if(!configError.isEmpty()){add(content,text(configError,13,0xffffb4ab,false),-2);gap(content,10);}
  fullButton("Import google-services.json",true,()->choose(CONFIG,"application/json",false));
  add(content,text("Package: "+CloudVault.PACK+"\nEnable Google provider and Firestore; register this APK's signing SHA-1/SHA-256. Then download the JSON.",13,MUTED,false),-2);
  gap(content,18);fullButton("Back to calculator",false,this::calculator);
 }
 private void login(){
  page("login","Private space","Sign in to your personal cloud vault",false);
  add(content,text("Your files are encrypted on-device. Your Google account identifies your vault; your vault password decrypts it.",16,TEXT,false),-2);gap(content,24);
  fullButton("Continue with Google",true,()->{external=true;startActivityForResult(google.getSignInIntent(),GOOGLE);});
  fullButton("Back to calculator",false,this::calculator);
 }
 private EditText field(String hint,boolean password){EditText e=new EditText(this);e.setTextColor(TEXT);e.setHintTextColor(MUTED);e.setHint(hint);e.setSingleLine(true);e.setPadding(dp(14),0,dp(14),0);e.setBackground(bg(PANEL,12));if(password){e.setInputType(129);e.setTransformationMethod(PasswordTransformationMethod.getInstance());}return e;}
 private void setup(boolean recovery){
  page("setup",recovery?"Set new password":"Create private vault",recovery?"Recovery key required":"Keep your encryption password somewhere safe",false);
  EditText recover=recovery?field("Recovery key",true):null;if(recovery){add(content,recover,52);gap(content,10);}
  EditText p=field("Vault password (12+ characters)",true),confirm=field("Confirm password",true);
  add(content,p,54);gap(content,10);add(content,confirm,54);gap(content,12);
  add(content,text("Use a strong, unique password. Gmail alone cannot recover encrypted media.",13,MUTED,false),-2);gap(content,12);
  fullButton(recovery?"Reset password":"Create encrypted vault",true,()->{
   String password=p.getText().toString(),again=confirm.getText().toString();
   if(password.length()<12||password.length()>128||!password.equals(again)){message("Passwords must match and contain 12–128 characters.");return;}
   String recoveryText=recovery?recover.getText().toString().trim():"";
   p.setText("");confirm.setText("");if(recover!=null)recover.setText("");
   job("Protecting your vault…",()->{
    byte[] key=null;String rec=null;
    try{
     if(recovery){key=VaultCrypto.unwrap(recoveryText.toCharArray(),VaultCrypto.un64(settings.getString("recoverySalt")),settings.getString("recoveryWrapped"),cloud.aad("recovery"));}
     else {key=VaultCrypto.random(32);rec=VaultCrypto.b64(VaultCrypto.random(32));}
     byte[] salt=VaultCrypto.random(16);
     Map<String,Object> values=CloudVault.map("salt",VaultCrypto.b64(salt),"wrapped",VaultCrypto.wrap(password.toCharArray(),salt,key,cloud.aad("password")));
     if(recovery)cloud.updateWrap(settings.getString("wrapped"),values);
     else{byte[] rs=VaultCrypto.random(16);values.put("recoverySalt",VaultCrypto.b64(rs));values.put("recoveryWrapped",VaultCrypto.wrap(rec.toCharArray(),rs,key,cloud.aad("recovery")));values.put("version",2L);cloud.create(values);}
     return new Object[]{key,rec,cloud.loadSettings()};
    }catch(Exception e){if(key!=null)Arrays.fill(key,(byte)0);throw e;}
   },result->{master=(byte[])result[0];settings=(DocumentSnapshot)result[2];if(result[1]!=null){
    page("recovery","Save recovery key","You will need this if you forget your password.",false);
    TextView r=text((String)result[1],19,LIME,true);r.setTextIsSelectable(true);add(content,r,-2);gap(content,18);
    add(content,text("Write it down or save it in a trusted password manager. Do not share it. Once you leave this page, the app cannot display it again.",15,TEXT,false),-2);gap(content,18);
    fullButton("I have saved my recovery key",true,()->{gallery();refresh();armTimeout();});
   }else {gallery();refresh();}});
  });
  fullButton("Back",false,this::lock);
 }
 private void unlock(boolean fromRetry){
  page("unlock","Unlock vault",cloud.auth.getCurrentUser().getEmail(),false);
  EditText p=field("Vault password",true);add(content,p,55);gap(content,14);
  fullButton("Unlock",true,()->{
   if(SystemClock.elapsedRealtime()<blockedUntil){message("Wait before trying again.");return;}
   String pass=p.getText().toString();p.setText("");if(pass.isEmpty()){message("Enter your vault password.");return;}
   job("Unlocking…",()->{try{return VaultCrypto.unwrap(pass.toCharArray(),VaultCrypto.un64(settings.getString("salt")),settings.getString("wrapped"),cloud.aad("password"));}catch(Exception e){failures++;if(failures>=3)blockedUntil=SystemClock.elapsedRealtime()+30000;throw new Exception("Wrong password or damaged vault settings.");}},key->{failures=0;master=key;armTimeout();gallery();refresh();});
  });
  fullButton("Forgot password / recovery key",false,()->setup(true));
  fullButton("Sign out",false,this::logout);
  fullButton("Back to calculator",false,this::lock);
 }
 private void armTimeout(){handler.removeCallbacks(timeout);if(master!=null)handler.postDelayed(timeout,5*60*1000);}
 @Override public void onUserInteraction(){super.onUserInteraction();armTimeout();}
 @Override protected void onStop(){super.onStop();if(!external&&master!=null)lock();}
 @Override protected void onDestroy(){handler.removeCallbacks(timeout);clearMaster();cleanPreview();worker.shutdown();super.onDestroy();}
 private void clearMaster(){if(master!=null){Arrays.fill(master,(byte)0);master=null;}items.clear();albumNames.clear();settings=null;}
 private void lock(){epoch++;handler.removeCallbacks(timeout);clearMaster();closeMedia();exportItem=null;expression="";formula="";calculator();}
 private void logout(){if(cloud!=null){cloud.auth.signOut();if(google!=null)google.signOut();}lock();}
 private void refresh(){
  if(master==null)return;final byte[] k=master.clone();
  job("Restoring encrypted library…",()->{
   try{List<Item> fs=new ArrayList<>();Map<String,String> as=new LinkedHashMap<>();
    for(DocumentSnapshot d:CloudVault.waitFor(cloud.albums().get(Source.SERVER)).getDocuments())as.put(d.getId(),CloudVault.str(VaultCrypto.open(k,VaultCrypto.un64(d.getString("name")),cloud.aad("album:"+d.getId()))));
    for(DocumentSnapshot d:CloudVault.waitFor(cloud.files().get(Source.SERVER)).getDocuments())fs.add(new Item(d,k,cloud));
    fs.sort((a,b)->Long.compare(b.date,a.date));return new Object[]{fs,as};
   }finally{Arrays.fill(k,(byte)0);}
  },value->{items=(List<Item>)value[0];albumNames=(Map<String,String>)value[1];gallery();});
 }
 private void gallery(){
  if(master==null){calculator();return;}
  page("gallery","Private vault","Encrypted cloud • "+cloud.auth.getCurrentUser().getEmail(),true);
  long photos=items.stream().filter(i->!i.video()&&!i.deleting).count(),videos=items.stream().filter(i->i.video()&&!i.deleting).count(),bytes=items.stream().filter(i->!i.deleting).mapToLong(i->i.size).sum();
  LinearLayout stats=row();for(String[] stat:new String[][]{{Long.toString(photos),"Photos"},{Long.toString(videos),"Videos"},{String.format(Locale.US,"%.1f",bytes/1048576.0),"MB"}}){LinearLayout box=column();box.setPadding(dp(12),dp(12),dp(8),dp(12));box.setBackground(bg(PANEL,16));add(box,text(stat[0],24,LIME,true),-2);add(box,text(stat[1],12,MUTED,false),-2);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(0,0,dp(6),0);stats.addView(box,lp);}add(content,stats,-2);gap(content,13);
  LinearLayout actions=row();TextView imp=button("+ Import",LIME,BG,()->choose(IMPORT,"*/*",true));actions.addView(imp,new LinearLayout.LayoutParams(0,dp(48),1));
  for(String label:new String[]{"Sync","Settings"}){TextView t=barButton(label,label.equals("Sync")?this::refresh:this::settingsPage);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(82),dp(48));lp.setMargins(dp(7),0,0,0);actions.addView(t,lp);}add(content,actions,-2);gap(content,14);
  LinearLayout filters=row();for(String s:new String[]{"all","photos","videos","albums"}){String title=s.substring(0,1).toUpperCase()+s.substring(1);TextView t=button(title,filter.equals(s)?LIME:PANEL,filter.equals(s)?BG:TEXT,()->{filter=s;albumFilter="";gallery();});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(40),1);lp.setMargins(0,0,dp(5),0);filters.addView(t,lp);}add(content,filters,-2);gap(content,12);
  if(filter.equals("albums")){fullButton("+ New album",false,()->albumDialog(null));for(Map.Entry<String,String> a:albumNames.entrySet()){String id=a.getKey();LinearLayout r=row();TextView label=button("▤  "+a.getValue(),PANEL,TEXT,()->{filter="all";albumFilter=id;gallery();});r.addView(label,new LinearLayout.LayoutParams(0,dp(50),1));TextView more=barButton("⋮",()->albumDialog(id));r.addView(more,new LinearLayout.LayoutParams(dp(48),dp(50)));add(content,r,-2);gap(content,7);}if(albumNames.isEmpty())add(content,text("No albums yet",15,MUTED,false),-2);return;}
  if(!albumFilter.isEmpty()){fullButton("Album: "+albumNames.getOrDefault(albumFilter,"Unknown")+"   ×",false,()->{albumFilter="";gallery();});}
  EditText search=field("Search file names",false);add(content,search,47);gap(content,12);
  LinearLayout list=column();add(content,list,-2);renderItems(list,"");
  search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){renderItems(list,s.toString());}public void afterTextChanged(Editable e){}});
 }
 private void renderItems(LinearLayout list,String query){
  list.removeAllViews();if(master==null)return;ArrayList<Item> results=new ArrayList<>();
  for(Item i:items)if((filter.equals("all")||filter.equals("photos")&&!i.video()||filter.equals("videos")&&i.video())&&(albumFilter.isEmpty()||albumFilter.equals(i.album))&&i.name.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))results.add(i);
  if(results.isEmpty()){gap(list,36);TextView empty=text("No files here yet",19,MUTED,true);empty.setGravity(Gravity.CENTER);add(list,empty,-2);gap(list,6);TextView detail=text("Import photos or videos to back them up.",13,MUTED,false);detail.setGravity(Gravity.CENTER);add(list,detail,-2);return;}
  // Page limits keep thumbnail decoding and view creation bounded.
  int count=Math.min(results.size(),visibleCount);
  for(int n=0;n<count;n+=2){LinearLayout r=row();for(int j=n;j<n+2;j++){if(j>=count){r.addView(new View(this),new LinearLayout.LayoutParams(0,dp(160),1));break;}Item i=results.get(j);LinearLayout card=column();card.setBackground(bg(PANEL,14));card.setPadding(dp(8),dp(8),dp(8),dp(7));
    FrameLayout preview=new FrameLayout(this);preview.setBackground(bg(LINE,10));preview.setClipToOutline(true);
    ImageView iv=new ImageView(this);iv.setScaleType(ImageView.ScaleType.CENTER_CROP);preview.addView(iv,new FrameLayout.LayoutParams(-1,-1));
    if(i.thumb!=null&&!i.thumb.isEmpty()){try{byte[] b=VaultCrypto.open(master,VaultCrypto.un64(i.thumb),cloud.aad("thumb:"+i.id));iv.setImageBitmap(BitmapFactory.decodeByteArray(b,0,b.length));Arrays.fill(b,(byte)0);}catch(Exception ignored){}}
    if(iv.getDrawable()==null){TextView glyph=text(i.video()?"▶":"▧",35,MUTED,true);glyph.setGravity(Gravity.CENTER);preview.addView(glyph,new FrameLayout.LayoutParams(-1,-1));}
    if(i.video()){TextView play=text("▶",17,TEXT,true);play.setGravity(Gravity.CENTER);play.setBackground(bg(0xbb101114,20));FrameLayout.LayoutParams pl=new FrameLayout.LayoutParams(dp(35),dp(35),Gravity.CENTER);preview.addView(play,pl);}
    add(card,preview,105);TextView title=text(i.name,13,TEXT,true);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);add(card,title,-2);add(card,text(i.deleting?"Incomplete / removal pending":String.format(Locale.US,"%.2f MB  •  backed up",i.size/1048576.0),11,i.deleting?0xffffb4ab:MUTED,false),-2);
    card.setOnClickListener(v->{if(i.deleting)deleteItem(i);else openItem(i);});card.setOnLongClickListener(v->{itemActions(i);return true;});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(0,0,dp(7),dp(8));r.addView(card,lp);}add(list,r,-2);}
  if(count<results.size())add(list,button("Load more ("+(results.size()-count)+")",PANEL,TEXT,()->{visibleCount+=40;renderItems(list,query);}),48);
 }
 private int visibleCount=40;
 private void choose(int what,String type,boolean multi){
  if(busy){message("Please wait.");return;}
  Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.setType(type);intent.addCategory(Intent.CATEGORY_OPENABLE);
  if(multi){intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);intent.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","video/*"});}
  external=true;try{startActivityForResult(intent,what);}catch(Exception e){external=false;message("No compatible file picker.");}
 }
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);external=false;armTimeout();
  if(result!=RESULT_OK||data==null)return;
  if(request==CONFIG){
   try{String cfg=CloudVault.str(CloudVault.read(getContentResolver().openInputStream(data.getData()),1024*1024));cloud=new CloudVault(this,cfg);getPreferences(0).edit().putString("firebaseConfig",cfg).apply();google=GoogleSignIn.getClient(this,new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).requestEmail().requestIdToken(cloud.webClientId).build());login();}catch(Exception e){configError=reason(e);configPage();}
  }else if(request==GOOGLE){
   try{GoogleSignInAccount account=GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException.class);if(account.getIdToken()==null)throw new Exception("Google ID token missing. Check Firebase OAuth configuration.");job("Signing in…",()->CloudVault.waitFor(cloud.auth.signInWithCredential(GoogleAuthProvider.getCredential(account.getIdToken(),null))),r->access());}
   catch(Exception e){message("Google sign-in failed. "+reason(e));}
  }else if(request==IMPORT&&master!=null){
   List<Uri> uris=new ArrayList<>();if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)uris.add(data.getClipData().getItemAt(i).getUri());}else if(data.getData()!=null)uris.add(data.getData());if(!uris.isEmpty())importFiles(uris);
  }else if(request==EXPORT&&master!=null&&exportItem!=null&&data.getData()!=null){Item i=exportItem;exportItem=null;byte[] k=master.clone();Uri dest=data.getData();job("Decrypting and exporting…",()->{byte[] plain=null;try{plain=download(i,k);try(OutputStream out=getContentResolver().openOutputStream(dest,"wt")){if(out==null)throw new IOException("Could not write destination");out.write(plain);}return true;}finally{Arrays.fill(k,(byte)0);if(plain!=null)Arrays.fill(plain,(byte)0);}},ok->message("Export saved to your selected location."));}
 }
 private String filename(Uri uri){
  try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()){String s=c.getString(0);if(s!=null&&!s.trim().isEmpty())return s.substring(0,Math.min(s.length(),180));}}catch(Exception ignored){}return "Media-"+System.currentTimeMillis();
 }
 private byte[] thumb(byte[] original,String mime,Uri uri){
  Bitmap b=null;try{
   if(mime.startsWith("image/")){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(original,0,original.length,o);o.inJustDecodeBounds=false;o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>400)o.inSampleSize*=2;b=BitmapFactory.decodeByteArray(original,0,original.length,o);}
   else {android.media.MediaMetadataRetriever retriever=new android.media.MediaMetadataRetriever();try{retriever.setDataSource(this,uri);if(Build.VERSION.SDK_INT>=27)b=retriever.getScaledFrameAtTime(0,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,256,256);}finally{retriever.release();}}
   if(b==null)return null;int w=b.getWidth(),h=b.getHeight();float scale=Math.min(1f,256f/Math.max(w,h));Bitmap scaled=Bitmap.createScaledBitmap(b,Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),true);ByteArrayOutputStream out=new ByteArrayOutputStream();scaled.compress(Bitmap.CompressFormat.JPEG,70,out);if(scaled!=b)scaled.recycle();return out.toByteArray();
  }catch(Exception e){return null;}finally{if(b!=null)b.recycle();}
 }
 private void importFiles(List<Uri> uris){
  byte[] k=master.clone();String album=albumFilter;int tag=epoch;
  job("Encrypting and uploading…",()->{
   int success=0;List<String> errors=new ArrayList<>();try{
    for(Uri uri:uris){if(tag!=epoch){errors.add("Remaining imports stopped because the vault locked.");break;}
     String name=filename(uri),mime=getContentResolver().getType(uri);byte[] plain=null;String id=UUID.randomUUID().toString();
     try{
      if(mime==null||(!mime.startsWith("image/")&&!mime.startsWith("video/")))throw new IOException("Unsupported media");
      plain=CloudVault.read(getContentResolver().openInputStream(uri),CloudVault.MAX_FILE);if(plain.length==0)throw new IOException("Empty file");
      byte[] encrypted=VaultCrypto.seal(k,plain,cloud.aad("file:"+id));
      JSONObject meta=new JSONObject().put("name",name).put("mime",mime).put("size",plain.length).put("date",System.currentTimeMillis());
      String encMeta=VaultCrypto.b64(VaultCrypto.seal(k,CloudVault.bytes(meta.toString()),cloud.aad("meta:"+id)));
      byte[] thumbnail=thumb(plain,mime,uri);String encThumb=thumbnail==null?"":VaultCrypto.b64(VaultCrypto.seal(k,thumbnail,cloud.aad("thumb:"+id)));
      Arrays.fill(plain,(byte)0);plain=null;
      // Store encrypted metadata first, then ciphertext. If an upload fails the pending record can be retried/removed rather than claimed as backed up.
      DocumentReference doc=cloud.files().document(id);
      String backend=cloud.backend();int chunks=backend.equals("firestore")?CloudVault.chunkCount(encrypted.length):0;
      Map<String,Object> record=CloudVault.map("meta",encMeta,"thumb",encThumb,"album",album,"deleting",true,"backend",backend,"chunks",chunks,"cipherBytes",encrypted.length);
      CloudVault.waitFor(doc.set(record));
      int done=success;
      if(backend.equals("firestore")){cloud.uploadChunks(doc,encrypted,percent->runOnUiThread(()->{if(tag==epoch&&status!=null)status.setText("Uploading "+(done+1)+"/"+uris.size()+" • "+percent+"%");}));}
      else{UploadTask task=cloud.storageFile(id).putBytes(encrypted,new StorageMetadata.Builder().setContentType("application/octet-stream").build());task.addOnProgressListener(snapshot->runOnUiThread(()->{if(tag==epoch&&status!=null)status.setText("Uploading "+(done+1)+"/"+uris.size()+" • "+(100*snapshot.getBytesTransferred()/Math.max(1,snapshot.getTotalByteCount()))+"%");}));
      CloudVault.waitFor(task);
      StorageMetadata md=CloudVault.waitFor(cloud.storageFile(id).getMetadata());
      if(md.getSizeBytes()!=encrypted.length)throw new IOException("Cloud size verification failed");}
      CloudVault.waitFor(doc.update("deleting",false));success++;
     }catch(Exception e){errors.add(name+": "+reason(e));}
     finally{if(plain!=null)Arrays.fill(plain,(byte)0);}
    }return new Object[]{success,errors};
   }finally{Arrays.fill(k,(byte)0);}
  },out->{int n=(Integer)out[0];List<String> errors=(List<String>)out[1];new AlertDialog.Builder(this).setTitle("Import finished").setMessage(n+" of "+uris.size()+" files safely backed up. Original files remain in your gallery. Verify backup before removing originals."+ (errors.isEmpty()?"":"\n\n"+String.join("\n",errors))).setPositiveButton("OK",(d,w)->refresh()).setOnCancelListener(d->refresh()).show();});
 }
 private byte[] download(Item i,byte[] k)throws Exception{
  byte[] cipher=i.backend.equals("firestore")?cloud.downloadChunks(i.id,i.chunks,i.cipherBytes):CloudVault.waitFor(cloud.storageFile(i.id).getBytes(CloudVault.MAX_FILE+64));
  return VaultCrypto.open(k,cipher,cloud.aad("file:"+i.id));
 }
 private void openItem(Item i){
  byte[] k=master.clone();job("Downloading and decrypting…",()->{try{return download(i,k);}finally{Arrays.fill(k,(byte)0);}},plain->{try{
   Dialog d=new Dialog(this);mediaDialog=d;d.setContentView(mediaContent(i,plain,d));d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);d.setOnDismissListener(v->{if(player!=null){player.stopPlayback();player=null;}cleanPreview();mediaDialog=null;});d.show();d.getWindow().setLayout(-1,-1);
  }catch(Exception e){message(reason(e));cleanPreview();}finally{Arrays.fill(plain,(byte)0);}});
 }
 private View mediaContent(Item i,byte[] plain,Dialog d)throws Exception{
  LinearLayout layout=column();layout.setPadding(dp(12),dp(12),dp(12),dp(14));layout.setBackgroundColor(BG);
  TextView title=text(i.name,16,TEXT,true);add(layout,title,-2);gap(layout,10);
  if(i.video()){
   viewing=File.createTempFile("vault-preview-",".video",getCacheDir());try(FileOutputStream o=new FileOutputStream(viewing)){o.write(plain);}
   player=new VideoView(this);player.setVideoPath(viewing.getAbsolutePath());MediaController mc=new MediaController(this);mc.setAnchorView(player);player.setMediaController(mc);layout.addView(player,new LinearLayout.LayoutParams(-1,0,1));player.setOnPreparedListener(mp->player.start());
  }else{
   ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(plain,0,plain.length,opts);opts.inJustDecodeBounds=false;opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>2048)opts.inSampleSize*=2;Bitmap b=BitmapFactory.decodeByteArray(plain,0,plain.length,opts);if(b==null)throw new IOException("Unsupported image preview; export to open.");image.setImageBitmap(b);layout.addView(image,new LinearLayout.LayoutParams(-1,0,1));
  }
  gap(layout,8);add(layout,button("Actions",LIME,BG,()->{d.dismiss();itemActions(i);}),48);gap(layout,8);add(layout,barButton("Close",d::dismiss),45);return layout;
 }
 private void cleanPreview(){if(viewing!=null){viewing.delete();viewing=null;}File[] files=getCacheDir().listFiles((f,n)->n.startsWith("vault-preview-"));if(files!=null)for(File f:files)f.delete();}
 private void closeMedia(){if(mediaDialog!=null)mediaDialog.dismiss();if(player!=null){player.stopPlayback();player=null;}cleanPreview();}
 private void itemActions(Item i){
  new AlertDialog.Builder(this).setTitle(i.name).setItems(new String[]{"Open","Export original","Move to album","Delete permanently"},(d,which)->{if(which==0)openItem(i);else if(which==1){
    if(busy){message("Please wait.");return;}exportItem=i;Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType(i.mime);intent.putExtra(Intent.EXTRA_TITLE,i.name);external=true;startActivityForResult(intent,EXPORT);
   }else if(which==2)moveItem(i);else deleteItem(i);}).show();
 }
 private void deleteItem(Item i){
  new AlertDialog.Builder(this).setTitle("Delete permanently?").setMessage("This removes the encrypted cloud copy from all devices. Export anything you want to keep.").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->job("Deleting cloud copy…",()->{
   DocumentReference doc=cloud.files().document(i.id);CloudVault.waitFor(doc.update("deleting",true));if(i.backend.equals("firestore"))cloud.removeChunks(doc);else try{CloudVault.waitFor(cloud.storageFile(i.id).delete());}catch(Exception e){Throwable t=e;while(t.getCause()!=null&&t.getCause()!=t)t=t.getCause();if(!(t instanceof StorageException)||((StorageException)t).getErrorCode()!=StorageException.ERROR_OBJECT_NOT_FOUND)throw e;}
   CloudVault.waitFor(doc.delete());return true;},ok->refresh())).show();
 }
 private void moveItem(Item i){
  ArrayList<String> ids=new ArrayList<>();ids.add("");ids.addAll(albumNames.keySet());String[] names=ids.stream().map(id->id.isEmpty()?"Unsorted":albumNames.get(id)).toArray(String[]::new);
  new AlertDialog.Builder(this).setTitle("Move to album").setItems(names,(d,w)->job("Updating album…",()->{CloudVault.waitFor(cloud.files().document(i.id).update("album",ids.get(w)));return true;},ok->refresh())).show();
 }
 private void albumDialog(String existing){
  EditText name=field("Album name",false);if(existing!=null)name.setText(albumNames.get(existing));AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(existing==null?"New album":"Rename album").setView(name).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
   String value=name.getText().toString().trim();if(value.isEmpty()||value.length()>100){message("Use 1–100 characters.");return;}byte[] k=master.clone();String id=existing==null?UUID.randomUUID().toString():existing;
   job("Saving album…",()->{try{String sealed=VaultCrypto.b64(VaultCrypto.seal(k,CloudVault.bytes(value),cloud.aad("album:"+id)));CloudVault.waitFor(cloud.albums().document(id).set(CloudVault.map("name",sealed)));return true;}finally{Arrays.fill(k,(byte)0);}},ok->refresh());
  });
  if(existing!=null)b.setNeutralButton("Delete",(d,w)->new AlertDialog.Builder(this).setTitle("Remove album?").setMessage("Media files are kept in the All tab.").setNegativeButton("Cancel",null).setPositiveButton("Remove",(a,z)->job("Removing album…",()->{CloudVault.waitFor(cloud.albums().document(existing).delete());return true;},ok->refresh())).show());b.show();
 }
 private void settingsPage(){
  page("settings","Settings",cloud.auth.getCurrentUser().getEmail(),true);
  fullButton("Change vault password",true,this::changePassword);
  fullButton("Set calculator shortcut PIN",false,this::shortcut);
  fullButton("Remove shortcut PIN",false,()->{getPreferences(0).edit().remove("shortcutSalt").remove("shortcutHash").apply();message("Shortcut removed. Long-press = to open private space.");});
  fullButton("Sync cloud library",false,this::refresh);
  fullButton("Sign out",false,this::logout);
  fullButton("Back to vault",false,this::gallery);
  add(content,text("Auto-lock: when backgrounded or after 5 minutes of inactivity. Maximum import size: 24 MB per file. Free Firestore project quotas apply; Cloud Storage is optional. The original gallery file is not removed automatically.",13,MUTED,false),-2);
 }
 private void shortcut(){
  EditText pin=field("6–12 digits",true);pin.setInputType(18);new AlertDialog.Builder(this).setTitle("Calculator shortcut PIN").setMessage("Opens the vault password screen. It never replaces the strong vault password.").setView(pin).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
   String val=pin.getText().toString();if(!val.matches("[0-9]{6,12}")){message("Use 6–12 digits.");return;}
   job("Saving shortcut…",()->{byte[] salt=VaultCrypto.random(16);return new String[]{VaultCrypto.b64(salt),VaultCrypto.pinHash(val,salt)};},s->{getPreferences(0).edit().putString("shortcutSalt",s[0]).putString("shortcutHash",s[1]).apply();message("Shortcut saved. Enter PIN + = on calculator.");});
  }).show();
 }
 private void changePassword(){
  page("change","Change password","Your media and recovery key remain unchanged.",true);
  EditText current=field("Current password",true),next=field("New password",true),confirm=field("Confirm new password",true);
  for(EditText e:new EditText[]{current,next,confirm}){add(content,e,52);gap(content,10);}
  fullButton("Update password",true,()->{String old=current.getText().toString(),p=next.getText().toString();if(p.length()<12||p.length()>128||!p.equals(confirm.getText().toString())){message("Use matching passwords of 12–128 characters.");return;}current.setText("");next.setText("");confirm.setText("");String wrap=settings.getString("wrapped"),salt=settings.getString("salt");
   job("Re-encrypting vault key…",()->{byte[] k=VaultCrypto.unwrap(old.toCharArray(),VaultCrypto.un64(salt),wrap,cloud.aad("password"));try{byte[] ns=VaultCrypto.random(16);cloud.updateWrap(wrap,CloudVault.map("salt",VaultCrypto.b64(ns),"wrapped",VaultCrypto.wrap(p.toCharArray(),ns,k,cloud.aad("password"))));return cloud.loadSettings();}finally{Arrays.fill(k,(byte)0);}},s->{settings=s;settingsPage();message("Password updated.");});});
  fullButton("Cancel",false,this::settingsPage);
 }
 @Override public void onBackPressed(){if(screen.equals("gallery")||screen.equals("calc")){if(screen.equals("gallery"))lock();else super.onBackPressed();}else if(master!=null)gallery();else lock();}
}
