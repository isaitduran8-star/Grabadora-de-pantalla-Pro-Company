package com.company.grabadorapantalla.pro;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Separate About screen with the app description and community links. */
public class AboutActivity extends Activity {
    @Override protected void onCreate(Bundle state){ThemeUtil.apply(this);super.onCreate(state);buildUi();}
    private void buildUi(){
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(12),dp(16),dp(16));
        Button back=new Button(this);back.setText("Volver");back.setContentDescription("Volver a Configuración");back.setOnClickListener(v->finish());root.addView(back,wrap());
        ScrollView scroll=new ScrollView(this);LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(4),dp(4),dp(4),dp(16));
        TextView heading=new TextView(this);heading.setText("Acerca de");heading.setTextSize(23);heading.setAccessibilityHeading(true);heading.setPadding(0,dp(8),0,dp(12));content.addView(heading,wrap());
        TextView description=new TextView(this);description.setText("Grabadora de pantalla Pro Company sirve para capturar en video lo que ocurre en la pantalla de tu dispositivo Android. Puedes elegir la calidad, los cuadros por segundo y la fuente de audio; pausar y reanudar; y administrar tus grabaciones para reproducirlas, compartirlas, renombrarlas o eliminarlas. Está diseñada para que grabes tutoriales y videos de forma sencilla y accesible. La captura requiere autorización de Android y se indica mediante una notificación mientras está activa. El audio interno depende de Android y de que la aplicación grabada permita su captura.\n\nDesarrollado por aplicaciones Company");description.setTextSize(17);description.setContentDescription(description.getText());content.addView(description,wrap());
        TextView linksTitle=new TextView(this);linksTitle.setText("Comunidad de aplicaciones Company");linksTitle.setTextSize(20);linksTitle.setAccessibilityHeading(true);linksTitle.setPadding(0,dp(18),0,dp(6));content.addView(linksTitle,wrap());
        addLinkButton(content,"Únete al canal de YouTube","https://youtube.com/@aplicacionescompany");
        addLinkButton(content,"Únete al grupo de WhatsApp","https://chat.whatsapp.com/DQL6sh5U7Eg04SBB3Zs61R?s=cl&p=a&iam=2");
        addLinkButton(content,"Únete al canal de Telegram","https://t.me/Aplicaciones5_6");
        addLinkButton(content,"Únete al grupo de Telegram","https://t.me/Aplicaciones7_7");
        addLinkButton(content,"Contactar a Aplicaciones Company por WhatsApp","https://wa.me/message/56AAVK4YDMJFL1");
        scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
    }
    private void addLinkButton(LinearLayout parent,String label,String url){Button button=new Button(this);button.setText(label);button.setContentDescription(label);button.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)));}catch(Exception e){Toast.makeText(this,"No se pudo abrir el enlace.",Toast.LENGTH_LONG).show();}});parent.addView(button,wrap());}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}private LinearLayout.LayoutParams wrap(){return new LinearLayout.LayoutParams(-1,-2);}
}
