package kr.glassai.app; import android.accessibilityservice.AccessibilityService; import android.os.*; import android.view.accessibility.AccessibilityNodeInfo; import android.widget.Toast; import java.util.*;
public class Sim{ interface W{void at(long t);} static int bad,ok; static String P="com.openai.chatgpt";
 static AccessibilityNodeInfo n(String d){AccessibilityNodeInfo x=new AccessibilityNodeInfo(d);x.pkg=P;return x;}
 static AccessibilityNodeInfo txt(String s,int y){AccessibilityNodeInfo x=n(null);x.t=s;x.y=y;x.click=false;return x;}
 static AccessibilityNodeInfo own(){AccessibilityNodeInfo r=n(null);r.pkg="kr.glassai.app";return r;}
 static AccessibilityNodeInfo r(AccessibilityNodeInfo... k){AccessibilityNodeInfo r=n(null);r.click=false;for(AccessibilityNodeInfo x:k)r.add(x);return r;}
 static void chk(String name,boolean c,String more){if(c)ok++;else bad++;System.out.println((c?"통과 ":"실패 ")+name+" "+more);}
 static void run(int kind,Ai ai,String name,W w,AccessibilityNodeInfo t,int clicks,int toasts){ SystemClock.now=1000;Toast.shown=0;Handler.next=null; AccessibilityService.ROOT=own(); DotCallService.press(kind,ai); int g=0; while(Handler.next!=null&&g++<900){SystemClock.now=Handler.at;Runnable x=Handler.next;Handler.next=null;w.at(SystemClock.now-1000);x.run();} chk(name,t.clicks==clicks&&Toast.shown==toasts&&g<900,"(클릭 "+t.clicks+", 안내 "+Toast.shown+", "+(SystemClock.now-1000)+"ms)"); }
 static W after(long ms,AccessibilityNodeInfo r){return x->{if(x>ms)AccessibilityService.ROOT=r;};}
 static void photoPolicy(String name,Ai ai,boolean attachment,String learned,int overlay,int expected){
   P=ai.pkg;Store.L=learned;SystemClock.now=1000;Handler.next=null;Toast.shown=0;
   AccessibilityNodeInfo box=n(null);box.edit=true;box.click=false;box.t="test question";box.y=200;
   AccessibilityNodeInfo send=n("Send"),dot=n("dot"),composer=r(box,send),screen=r(composer,dot);
   if(attachment)composer.add(n("Remove image"));
   AccessibilityService.ROOT=screen;DotCallService.afterShare(ai,"test question",true,false,null);
   int loops=0;while(Handler.next!=null&&loops++<900){SystemClock.now=Handler.at;long elapsed=SystemClock.now-1000;Runnable next=Handler.next;Handler.next=null;
     if(overlay!=0&&elapsed>=600&&elapsed<1400){AccessibilityNodeInfo layer=n(null);layer.pkg=overlay==1?"com.android.systemui":"unrelated.app";AccessibilityService.ROOT=layer;}else AccessibilityService.ROOT=screen;
     next.run();}
   chk(name,send.clicks==expected&&dot.clicks==0,"send="+send.clicks+" dot="+dot.clicks);Store.L="";P="com.openai.chatgpt";
 }
 static void photoEdge(String name,Ai ai,int mode){
   P=ai.pkg;Store.L="";SystemClock.now=1000;Handler.next=null;Toast.shown=0;
   AccessibilityNodeInfo box=n(null);box.edit=true;box.click=false;box.y=200;box.t=mode==1?"different draft":"test question";
   AccessibilityNodeInfo send=n("Send"),second=n("Send"),composer=r(box,send),screen=r(composer);
   AccessibilityNodeInfo marker=n("Remove image");
   if(mode==2)screen.add(marker);else composer.add(marker);
   if(mode==3)composer.add(second);
   if(mode==6){AccessibilityNodeInfo other=n(null);other.pkg="unrelated.app";screen=other;}
   AccessibilityService.ROOT=screen;
   DotCallService.afterShare(ai,"test question",true,false,null,mode==4?2:1);
   int loops=0;while(Handler.next!=null&&loops++<900){SystemClock.now=Handler.at;long elapsed=SystemClock.now-1000;Runnable next=Handler.next;Handler.next=null;
     if(mode==5&&elapsed>=600){AccessibilityNodeInfo overlay=n(null);overlay.pkg="com.android.systemui";AccessibilityService.ROOT=overlay;}
     next.run();}
   chk(name,send.clicks==(mode==7?1:0)&&second.clicks==0,"send="+send.clicks+" second="+second.clicks);P="com.openai.chatgpt";
 }
 static void flatPhoto(String name,Ai ai,int mode,int expected){
   P=ai.pkg;Store.L="";SystemClock.now=1000;Handler.next=null;Toast.shown=0;
   AccessibilityNodeInfo box=n(null);box.edit=true;box.click=false;box.t=mode==2?"\uFFFCtest question":"test question";box.y=200;
   AccessibilityNodeInfo send=n("Send"),marker=n("Remove image");send.y=205;marker.y=mode==1?20:183;
   AccessibilityNodeInfo screen=r(box,marker,send);
   if(mode==3){AccessibilityNodeInfo second=n(null);second.edit=true;second.click=false;second.y=50;screen.add(second);}
   AccessibilityService.ROOT=screen;DotCallService.afterShare(ai,"test question",true,false,null);
   int loops=0;while(Handler.next!=null&&loops++<900){SystemClock.now=Handler.at;Runnable next=Handler.next;Handler.next=null;next.run();}
   String gate=Store.NOTES.get("sendGate_"+ai.name());
   chk(name,send.clicks==expected&&gate!=null&&!gate.contains("test question"),"send="+send.clicks);P="com.openai.chatgpt";
 }
 static void fillPhoto(int mode,int sets,int clicks){
 P=Ai.GEMINI.pkg;SystemClock.now=1000;Handler.next=null;Toast.shown=0;
 AccessibilityNodeInfo box=n(null);box.edit=true;box.click=false;box.y=200;
 box.t=mode==1?"placeholder":mode==2?"existing draft":"";box.hint=mode==1;
 AccessibilityNodeInfo send=n("Send"),marker=n("Remove image");send.y=205;marker.y=183;
 AccessibilityNodeInfo screen=r(box,send);
 if(mode!=3)screen.add(marker);
 if(mode==4)screen.pkg="unrelated.app";
 if(mode==5){AccessibilityNodeInfo search=n(null);search.edit=true;screen.add(search);}
 if(mode==6)box.canType=false;
 if(mode==7)box.on=()->{box.t="";box.hint=false;};
 if(mode==8)send.en=false;
 if(mode==9)screen.add(n("Remove image"));
 if(mode==10)box.on=()->{marker.en=false;};
 AccessibilityService.ROOT=screen;DotCallService.afterShare(Ai.GEMINI,"test question",true,false,null);
 int loops=0;while(Handler.next!=null&&loops++<900){SystemClock.now=Handler.at;Runnable next=Handler.next;Handler.next=null;next.run();}
 chk("Photo fill case "+mode,box.sets==sets&&send.clicks==clicks&&(mode!=2||box.t.equals("existing draft")),"sets="+box.sets+" send="+send.clicks);
 P="com.openai.chatgpt";
 }
 static void photoStructure(int mode){
 P=Ai.GPT.pkg;SystemClock.now=1000;Handler.next=null;Toast.shown=0;
 AccessibilityNodeInfo box=n(null);box.edit=true;box.click=false;box.t="test question";box.y=200;
 AccessibilityNodeInfo send=n("Send"),image=n("private title"),icon=n("private icon");
 send.y=205;image.y=183;icon.y=190;image.cls="android.widget.ImageView";icon.cls="android.widget.ImageButton";
 AccessibilityNodeInfo screen=r(box,send,image,icon);
 if(mode==1){screen.pkg="com.google.android.googlequicksearchbox";}
 if(mode==2){screen.pkg="private.other.app";}
 AccessibilityService.ROOT=screen;String[] result={null};
 DotCallService.afterShare(mode==0?Ai.GPT:Ai.GEMINI,"test question",true,false,(a,b)->result[0]=b);
 int loops=0;while(Handler.next!=null&&loops++<900){SystemClock.now=Handler.at;Runnable next=Handler.next;Handler.next=null;next.run();}
 String gate=Store.NOTES.get("sendGate_"+(mode==0?Ai.GPT:Ai.GEMINI).name());
 boolean safe=send.clicks==0&&image.clicks==0&&icon.clicks==0&&gate!=null&&!gate.contains("private")&&!gate.contains("test question");
 if(mode==0)safe=safe&&gate.contains("nearImages=1")&&gate.contains("nearImageButtons=1")&&!DotCallService.lastLabels.contains("private")&&result[0]!=null&&result[0].contains("manual");
 else safe=safe&&gate.contains(mode==1?"google-host":"other-app");
 chk("Structural privacy and manual case "+mode,safe,"gate="+gate+" result="+result[0]);
 P=Ai.GPT.pkg;
 }
 static void visualGate(int mode){
 P=Ai.GPT.pkg;SystemClock.now=1000;Handler.next=null;Toast.shown=0;
 AccessibilityNodeInfo box=n(null);box.edit=true;box.click=false;box.t="test question";box.y=200;
 AccessibilityNodeInfo send=n("Send"),image=n("unknown image");send.y=205;image.y=183;
 AccessibilityNodeInfo screen=r(box,send,image);VisualPhotoProof visual=new VisualPhotoProof();
 visual.positive=mode==0||mode==2||mode==3||mode==4||mode==5||mode==6;
 AccessibilityService.ROOT=own();
 DotCallService.afterShareVisual(Ai.GPT,"test question",true,false,null,mode==4?2:1,visual);
 int loops=0;while(Handler.next!=null&&loops++<900){SystemClock.now=Handler.at;long elapsed=SystemClock.now-1000;Runnable next=Handler.next;Handler.next=null;
 if(elapsed>700)AccessibilityService.ROOT=screen;
 if(mode==2 && elapsed>1200)AccessibilityService.ROOT=own();
 if(mode==3)box.t="changed draft";
 if((mode==5||mode==6) && elapsed>=1200 && elapsed<1900){
    AccessibilityNodeInfo overlay=n(null);overlay.pkg=mode==5?"com.android.systemui":"private.other.app";
    AccessibilityService.ROOT=overlay;
 }
 if(mode==7 && elapsed>=3200 && elapsed<3800){AccessibilityNodeInfo overlay=n(null);overlay.pkg="com.android.systemui";AccessibilityService.ROOT=overlay;}
 next.run();}
 chk("Visual guard mode "+mode,send.clicks==((mode==0||mode==5)?1:0)&&((mode==0||mode==5)?visual.calls==1:(mode==1||mode==7)?visual.calls>0:visual.calls==0),"send="+send.clicks+" checks="+visual.calls);
 P=Ai.GPT.pkg;
 }
 public static void main(String[] a){ new DotCallService().onServiceConnected(); int T=0,S=1;
  for(String[] L:new String[][]{{"Dot","Call"},{"닷","통화"}}){AccessibilityNodeInfo t=n(L[0]),c=n(L[1]);t.sel=true;run(T,Ai.DOT,"닷 화면 바로 열림 "+L[1],after(1500,r(t,c)),c,1,0);}
  {AccessibilityNodeInfo t=n("Dot"),c=n("Call"),q=r(t);t.on=()->{t.sel=true;q.add(c);};run(T,Ai.DOT,"닷 탭 누르고 통화",after(800,q),c,1,0);}
  {AccessibilityNodeInfo c=n("Call");run(T,Ai.DOT,"탭 이름 모름",after(800,r(c)),c,1,0);}
  {AccessibilityNodeInfo t=n("Dot"),c=n("Call");t.sel=true;run(T,Ai.DOT,"통화 버튼 둘이면 안 누름",after(800,r(t,c,n("Call"))),c,0,1);}
  {AccessibilityNodeInfo c=n("Call");run(T,Ai.DOT,"버튼 없음 안내",after(800,r(n("다른"))),c,0,1);}
  {AccessibilityNodeInfo t=n("Dot"),c=n("Call"),q=r(t);run(T,Ai.DOT,"도중에 나가면 취소",x->AccessibilityService.ROOT=x<800?own():x<2000?q:x<4000?own():r(t,c),c,0,0);}
  {AccessibilityNodeInfo c=n(null);c.click=false;c.t="통화";AccessibilityNodeInfo q=r(c);run(T,Ai.DOT,"대화 속 글자 '통화'는 안 누름",after(800,q),c,0,1);}
  Store.L="보이스 콜";{AccessibilityNodeInfo t=n("Dot"),c=n("보이스 콜");t.sel=true;run(T,Ai.DOT,"가르친 이름으로 통화",after(800,r(t,c)),c,1,0);}
  Store.L="없는 이름";{AccessibilityNodeInfo t=n("Dot"),c=n("Call");t.sel=true;run(T,Ai.DOT,"가르친 이름이 없으면 기본 이름",after(800,r(t,c)),c,1,0);} Store.L="";
  {AccessibilityNodeInfo c=n("Send"),q=r(c);c.en=false;run(S,Ai.GPT,"사진 올라간 뒤 전송",x->{if(x>800)AccessibilityService.ROOT=q;if(x>6000)c.en=true;},c,1,0);}
  {AccessibilityNodeInfo c=n("전송"),q=r(c);run(S,Ai.DOT,"전송 버튼 깜빡임은 무시",x->{if(x>800)AccessibilityService.ROOT=q;c.en=!(x>1500&&x<5000);},c,1,0);}
  P="com.anthropic.claude";{AccessibilityNodeInfo c=n("음성 모드");run(T,Ai.CLAUDE,"Claude 음성",after(800,r(c)),c,1,0);}
  P="com.google.android.apps.bard";{AccessibilityNodeInfo c=n("Open Gemini Live");run(T,Ai.GEMINI,"Gemini Live",after(800,r(c)),c,1,0);}
  P="com.openai.chatgpt";{AccessibilityNodeInfo c=n("음성 모드");run(T,Ai.CLAUDE,"다른 앱 화면은 안 누름",after(800,r(c)),c,0,0);}
  {DotCallService.teach(P);SystemClock.now=5000;AccessibilityNodeInfo txt=n(null);txt.t="제목";txt.click=false;AccessibilityService.ROOT=r(n("전화 걸기"),txt);Runnable x=Handler.next;x.run();AccessibilityService.ROOT=own();Handler.next.run();List<String> l=DotCallService.finishTeaching();chk("가르치기: 누를 수 있는 이름만",l.equals(Arrays.asList("전화 걸기")),l.toString());}
  {PhotoWatch w=new PhotoWatch(100_000,7);chk("사진: 예전 것 무시",w.check(new long[]{7,90,5},101_000)==0,"");chk("사진: 저장 중 대기",w.check(new long[]{8,101,5},102_000)==0&&w.check(new long[]{8,101,9},103_000)==0,"");chk("사진: 저장 끝나면 전달",w.check(new long[]{8,101,9},104_000)==1,"");chk("사진: 2분 지나면 끝",new PhotoWatch(0,-1).check(null,120_001)==2,"");}
  chk("끝난 뒤에는 업데이트 가능",!DotCallService.busy(),"");DotCallService.press(1,Ai.GPT);chk("버튼 찾는 중에는 업데이트 미룸",DotCallService.busy(),"");
  {String[] H={null};String Q="이 사진에 보이는 것이 무엇인지 한국어로 짧게 설명해줘."; AccessibilityNodeInfo box=n(null);box.edit=true;box.t=Q;box.click=false; AccessibilityNodeInfo old=txt("새 채팅",0),send=n("전송"),q=txt(Q,20),ans=txt("생각 중",40),stop=n("중지"),note=txt("ChatGPT는 실수를 할 수 있습니다.",90); AccessibilityNodeInfo scr=r(old,box,send); long[] at={0}; send.on=()->{at[0]=SystemClock.now;box.t="";send.en=false;scr.add(q);scr.add(ans);scr.add(stop);scr.add(note);};
   Speaker.said=null;SystemClock.now=1000;Handler.next=null;AccessibilityService.ROOT=scr;DotCallService.afterTextShare(Ai.GPT,Q,true,true,(x1,p1)->H[0]=x1);int g=0;while(Handler.next!=null&&g++<900){SystemClock.now=Handler.at;Runnable x=Handler.next;Handler.next=null;long d=at[0]==0?-1:SystemClock.now-at[0];if(d>3000)ans.t="첫 문장입니다.";if(d>9000){ans.t="첫 문장입니다. 끝 문장입니다.";stop.vis=false;}x.run();}
   chk("답이 끝난 뒤 답만 읽기","첫 문장입니다. 끝 문장입니다.".equals(Speaker.said),"["+Speaker.said+"]");
   chk("읽은 답을 기록에도 넘김","첫 문장입니다. 끝 문장입니다.".equals(H[0]),"["+H[0]+"]");
   box.t=Q;send.en=true;AccessibilityNodeInfo s2=r(old,box,send);send.on=null;Speaker.said=null;Handler.next=null;SystemClock.now=1000;AccessibilityService.ROOT=s2;DotCallService.afterTextShare(Ai.GPT,Q,false,true,null);g=0;int c0=send.clicks;AccessibilityNodeInfo a2=txt("답변입니다.",40);while(Handler.next!=null&&g++<900){SystemClock.now=Handler.at;Runnable x=Handler.next;Handler.next=null;if(SystemClock.now>20000&&!box.t.isEmpty()){box.t="";s2.add(q);s2.add(a2);}x.run();}
   chk("직접 전송해도 답 읽기","답변입니다.".equals(Speaker.said)&&send.clicks==c0,"["+Speaker.said+"]");}
  {String[] H={null,null};String Q="이거 얼마야";DotCallService.Heard h=(x1,p1)->{H[0]=x1;H[1]=p1;};
   java.util.function.IntConsumer go=lim->{int g=0;while(Handler.next!=null&&g++<lim){SystemClock.now=Handler.at;Runnable x=Handler.next;Handler.next=null;x.run();}};
   AccessibilityNodeInfo box=n(null);box.edit=true;box.t=Q;box.click=false;
   Speaker.said=null;Handler.next=null;SystemClock.now=1000;AccessibilityService.ROOT=r(box,n("다른"));DotCallService.afterTextShare(Ai.GPT,Q,true,false,h);go.accept(900);chk("전송 버튼 없으면 까닭을 알림",H[0]==null&&H[1]!=null&&H[1].contains("전송 버튼")&&Speaker.said==null,H[1]);
   AccessibilityNodeInfo send=n("전송"),scr=r(box,send);send.on=()->{box.t="";send.en=false;scr.add(txt(Q,20));scr.add(txt("삼천 원입니다.",40));};
   H[1]="x";Handler.next=null;SystemClock.now=1000;AccessibilityService.ROOT=scr;DotCallService.afterTextShare(Ai.GPT,Q,true,false,h);go.accept(900);chk("소리 없이 기록만","삼천 원입니다.".equals(H[0])&&H[1]==null&&Speaker.said==null,"["+H[0]+"] "+Speaker.said);
   H[0]=null;H[1]=null;box.t=Q;send.en=true;AccessibilityNodeInfo s3=r(box,send);send.on=()->{box.t="";send.en=false;s3.add(txt(Q,20));};
   Handler.next=null;SystemClock.now=1000;AccessibilityService.ROOT=s3;DotCallService.afterTextShare(Ai.GPT,Q,true,true,h);go.accept(30);AccessibilityService.ROOT=own();go.accept(900);chk("도중에 나가면 까닭을 알리고 끝",H[0]==null&&H[1]!=null&&H[1].contains("나감")&&!DotCallService.busy(),H[1]);}
  {String[] H={null,null};DotCallService.Heard h=(x1,p1)->{H[0]=x1;H[1]=p1;};
   java.util.function.IntConsumer go=lim->{int g=0;while(Handler.next!=null&&g++<lim){SystemClock.now=Handler.at;Runnable x=Handler.next;Handler.next=null;x.run();}};
   AccessibilityNodeInfo find=n(null),box=n(null),send=n("전송");find.edit=box.edit=true;find.click=box.click=false;find.t="";box.t="";find.y=0;box.y=200;send.en=false;
   AccessibilityNodeInfo scr=r(find,txt("이거 얼마야",20),txt("삼천 원입니다.",40),box,send);box.on=()->send.en=true;send.on=()->{send.en=false;box.t="";scr.add(txt("왜",60));scr.add(txt("왜냐하면 재료가 비쌉니다.",80));};
   Speaker.said=null;Handler.next=null;SystemClock.now=1000;AccessibilityService.ROOT=scr;DotCallService.followUp(Ai.GPT,"왜",h);go.accept(900);
   chk("이어서 묻고 새 답만 읽기","왜냐하면 재료가 비쌉니다.".equals(H[0])&&H[0].equals(Speaker.said)&&send.clicks==1&&find.t.isEmpty(),"["+H[0]+"]");
   chk("지금 보이는 앱 확인",DotCallService.isShowing(Ai.GPT)&&!DotCallService.isShowing(Ai.CLAUDE),"");
   int c0=send.clicks;Handler.next=null;SystemClock.now=1000;AccessibilityService.ROOT=r(txt("글만 있음",20),send);DotCallService.followUp(Ai.GPT,"왜",h);go.accept(900);chk("입력창 없으면 안 누르고 까닭을 알림",H[0]==null&&"입력창을 찾지 못함".equals(H[1])&&send.clicks==c0&&!DotCallService.busy(),H[1]);}
  {LegacyGuard.enabled=true;AccessibilityNodeInfo c=n("Call");run(T,Ai.DOT,"Legacy service blocks new press",after(800,r(c)),c,0,0);LegacyGuard.enabled=false;}
  {AccessibilityNodeInfo c=n("Call");run(T,Ai.DOT,"Legacy service enabled mid-request stops Next",x->{LegacyGuard.enabled=true;AccessibilityService.ROOT=r(c);},c,0,0);LegacyGuard.enabled=false;}
  photoPolicy("Photo attachment missing: no click",Ai.GPT,false,"",0,0);
  photoPolicy("Wrong learned dot alias: only verified send",Ai.GPT,true,"dot",0,1);
  photoPolicy("Known system overlay returns to target",Ai.CLAUDE,true,"",1,1);
  photoPolicy("Actual departure cancels send",Ai.CLAUDE,true,"",2,0);
  photoEdge("Wrong draft: no click",Ai.GPT,1);
  photoEdge("Historic image outside composer: no click",Ai.CLAUDE,2);
  photoEdge("Two send buttons: no click",Ai.GEMINI,3);
  photoEdge("Expected two attachments but only one: no click",Ai.GPT,4);
  photoEdge("System overlay timeout: no click",Ai.CLAUDE,5);
  photoEdge("Gemini package never appears: no click",Ai.GEMINI,6);
  photoEdge("Same send button remains visible: exactly one click",Ai.GPT,7);
  flatPhoto("Flat ChatGPT composer with exact local attachment and send",Ai.GPT,0,1);
  flatPhoto("Flat Claude composer with exact local attachment and send",Ai.CLAUDE,0,1);
  flatPhoto("Flat Gemini composer with exact local attachment and send",Ai.GEMINI,0,1);
  flatPhoto("Flat historic attachment far from composer blocks",Ai.GPT,1,0);
  flatPhoto("Inline attachment placeholder keeps exact question",Ai.GPT,2,1);
  flatPhoto("Flat two editable boxes blocks",Ai.GPT,3,0);
  fillPhoto(0,1,1);fillPhoto(1,1,1);fillPhoto(2,0,0);fillPhoto(3,0,0);fillPhoto(4,0,0);fillPhoto(5,0,0);fillPhoto(6,1,0);fillPhoto(7,1,0);fillPhoto(8,0,0);fillPhoto(9,0,0);fillPhoto(10,1,0);
 photoStructure(0);photoStructure(1);photoStructure(2);
 visualGate(0);visualGate(1);visualGate(2);visualGate(3);visualGate(4);visualGate(5);visualGate(6);visualGate(7);
 System.out.println("통과 "+ok+", 실패 "+bad);System.exit(bad); } }
