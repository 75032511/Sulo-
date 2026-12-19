"""Run the shipping payment widgets against small, offline lifecycle fakes."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess
ROOT=Path(__file__).resolve().parent
fixtures={
'android.util.AttributeSet':'public interface AttributeSet {}',
'android.content.Context':'''public class Context {
 public android.content.res.Resources getResources(){return new android.content.res.Resources();}
 public String getPackageName(){return "test";}
}''',
'android.content.res.Resources':'''public class Resources {
 public int getIdentifier(String s,String type,String app){return s.hashCode();}
}''',
'android.text.Editable':'public interface Editable extends CharSequence {}',
'android.text.TextWatcher':'''public interface TextWatcher{
 void beforeTextChanged(CharSequence s,int start,int count,int after);
 void onTextChanged(CharSequence s,int start,int before,int count);
 void afterTextChanged(Editable e);
}''',
'android.view.ViewTreeObserver':'''public class ViewTreeObserver{
 public interface OnPreDrawListener{boolean onPreDraw();}
 public boolean isAlive(){return true;}
 public void addOnPreDrawListener(OnPreDrawListener v){}
 public void removeOnPreDrawListener(OnPreDrawListener v){}
}''',
'android.view.View':'''public class View {
 public static final int GONE=8, IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
 public android.content.Context getContext(){return new android.content.Context();}
 private View parent;
 public boolean enabled=true,shown=true,clickable=true;
 public int importance;
 public Runnable listener;
 public java.util.Map<Integer,View> rows=new java.util.HashMap<>();
 public void add(String key,View v){rows.put(key.hashCode(),v);v.parent=this;}
 public View getParent(){return parent;}
 @SuppressWarnings("unchecked") public <T extends View>T findViewById(int key){return (T)rows.get(key);}
 public boolean hasOnClickListeners(){return listener!=null;}
 public void setVisibility(int v){shown=v!=GONE;}
 public void setEnabled(boolean e){enabled=e;}
 public void setClickable(boolean on){clickable=on;}
 public void setImportantForAccessibility(int v){importance=v;}
 public boolean isEnabled(){return enabled;}
 public boolean isShown(){return shown;}
 public boolean callOnClick(){if(listener==null)return false;listener.run();return true;}
 public boolean performClick(){return callOnClick();}
 public void invalidate(){}
 public ViewTreeObserver getViewTreeObserver(){return new ViewTreeObserver();}
 protected void onAttachedToWindow(){}
 protected void onDetachedFromWindow(){}
}''',
'android.widget.TextView':'''public class TextView extends android.view.View{
 public enum BufferType{NORMAL}
 public TextView(android.content.Context c,android.util.AttributeSet a){}
 public CharSequence text;
 public int color;
 public android.text.TextWatcher watcher;
 public void addTextChangedListener(android.text.TextWatcher w){watcher=w;}
 public void removeTextChangedListener(android.text.TextWatcher w){watcher=null;}
 public void setText(CharSequence s,BufferType t){text=s;}
 public void setTextColor(int n){color=n;}
}''',
'com.nebula.suli.Check':'''import android.view.View;
import android.widget.TextView;
import android.content.Context;
public class Check {
 static int choice=2,paid=0,checks=0;
 static void check(boolean x){checks++;if(!x)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
 Context c=new Context();
 View sheet=new View(),wx=new View();
 TextView amount=new DryerPayUi.Amount(c,null);
 DryerPayUi.Alipay alipay=new DryerPayUi.Alipay(c,null);
 DryerPayUi.Wallet wallet=new DryerPayUi.Wallet(c,null);
 DryerPayUi.Confirm confirm=new DryerPayUi.Confirm(c,null);
 TextView balance=new TextView(c,null);
 sheet.add("wechat_pay_layout",wx);sheet.add("ali_pay_layout",alipay);
 sheet.add("account_pay_layout",wallet);sheet.add("account_money",balance);
 sheet.add("pay_btn",confirm);
 wallet.listener=()->choice=3;alipay.listener=()->choice=1;
 confirm.listener=()->{check(choice!=2);paid++;};
 alipay.onAttachedToWindow();
 check(!wx.shown&&!wx.enabled&&!wx.clickable&&wx.importance==4);
 check(confirm.performClick());check(choice==1&&paid==1);
 for(int late:new int[]{2,3}) {
    balance.watcher.afterTextChanged(null); choice=late;
    alipay.onPreDraw();check(choice==1&&paid==1);
 }
 wallet.performClick();check(choice==3);
 balance.watcher.afterTextChanged(null);choice=2;
 check(confirm.performClick());check(choice==3&&paid==2);
 wallet.setEnabled(false);balance.watcher.afterTextChanged(null);choice=2;
 check(confirm.performClick());check(choice==1&&paid==3);
 wallet.setEnabled(true);
 alipay.performClick();check(choice==1&&paid==3);
 check(confirm.performClick());check(paid==4);
 amount.setText(new StringBuilder("0.20元"),TextView.BufferType.NORMAL);
 check(amount.text instanceof String && amount.text.equals("0.20元") && amount.color==0xff0b5be4);
 alipay.onDetachedFromWindow();check(balance.watcher==null);
 alipay.onAttachedToWindow();alipay.onPreDraw();check(choice==1&&paid==4);
 System.out.println("PASS: "+checks+" offline payment widget checks");
 }
}'''
}
for typ in ['LinearLayout','RelativeLayout','Button']:
    fixtures['android.widget.'+typ]='public class '+typ+' extends android.view.View{public '+typ+'(android.content.Context c,android.util.AttributeSet a){}}'
with TemporaryDirectory(prefix='solu-pay-test-') as tmp:
    work=Path(tmp)
    sources=[str(ROOT/'bridge/com/nebula/suli/DryerPayUi.java')]
    for key,body in fixtures.items():
        pkg,_,name=key.rpartition('.')
        f=work/(name+'.java')
        f.write_text('package '+pkg+';\n'+body,encoding='utf-8')
        sources.append(str(f))
    subprocess.run(['javac','--release','11','-encoding','UTF-8','-d',str(work),*sources],check=True)
    subprocess.run(['java','-cp',str(work),'com.nebula.suli.Check'],check=True)
