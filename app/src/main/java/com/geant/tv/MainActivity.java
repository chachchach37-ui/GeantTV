package com.geant.tv;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private TextView logView;
    private Button scanBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0B0F19"));
        root.setPadding(40, 60, 40, 40);

        TextView title = new TextView(this);
        title.setText("GeantTV • المستكشف الذكي");
        title.setTextColor(Color.parseColor("#10B981"));
        title.setTextSize(22);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("فحص اتصال رسيفر GN-M4 MINI EVO عبر Hotspot");
        subtitle.setTextColor(Color.parseColor("#9CA3AF"));
        subtitle.setTextSize(14);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, 10, 0, 40);
        root.addView(subtitle);

        scanBtn = new Button(this);
        scanBtn.setText("🔍 فحص الشبكة واكتشاف الرسيفر");
        scanBtn.setBackgroundColor(Color.parseColor("#10B981"));
        scanBtn.setTextColor(Color.WHITE);
        scanBtn.setTextSize(16);
        scanBtn.setPadding(20, 30, 20, 30);
        root.addView(scanBtn);

        ScrollView scroll = new ScrollView(this);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollParams.topMargin = 30;
        scroll.setLayoutParams(scrollParams);
        scroll.setBackgroundColor(Color.parseColor("#111827"));
        scroll.setPadding(30, 30, 30, 30);

        logView = new TextView(this);
        logView.setText("جاهز للفحص...\nتأكد من تشغيل Hotspot واتصال الرسيفر به ثم اضغط الزر أعلاه.");
        logView.setTextColor(Color.parseColor("#E5E7EB"));
        logView.setTextSize(14);
        scroll.addView(logView);
        root.addView(scroll);

        setContentView(root);

        scanBtn.setOnClickListener(v -> startDiscovery());
    }

    private void appendLog(String msg) {
        runOnUiThread(() -> logView.append("\n\n" + msg));
    }

    private void startDiscovery() {
        scanBtn.setEnabled(false);
        logView.setText("⏳ جاري البحث عن الأجهزة المتصلة بنقطة الاتصال...");

        new Thread(() -> {
            List<String> ips = getConnectedHotspotIps();
            if (ips.isEmpty()) {
                appendLog("⚠️ جاري فحص النطاق الشائع لنقطة الاتصال 192.168.43.x...");
                for (int i = 2; i <= 254; i++) {
                    ips.add("192.168.43." + i);
                }
            } else {
                appendLog("✅ الأجهزة المكتشفة على Hotspot:\n" + ips.toString());
            }

            int[] ports = {20000, 80, 8080, 554, 1935, 8000, 9981};
            boolean foundAny = false;

            for (String ip : ips) {
                for (int port : ports) {
                    try (Socket socket = new Socket()) {
                        socket.connect(new InetSocketAddress(ip, port), 150);
                        foundAny = true;
                        appendLog("🎯 تم العثور على منفذ مفتوح!\nIP: " + ip + " | Port: " + port);
                        if (port == 20000) {
                            testSunplusHandshake(ip, port);
                        }
                    } catch (Exception ignored) {
                    }
                }
            }

            if (!foundAny) {
                appendLog("❌ لم يتم العثور على منافذ مفتوحة. تأكد أن الرسيفر متصل بالـ Hotspot.");
            } else {
                appendLog("🏁 اكتمل الفحص! أرسل لقطة لهذه الشاشة لنبني قائمة القنوات ومشغل LibVLC.");
            }
            runOnUiThread(() -> scanBtn.setEnabled(true));
        }).start();
    }

    private void testSunplusHandshake(String ip, int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(ip, port), 1000);
            s.setSoTimeout(1500);
            OutputStream out = s.getOutputStream();
            String hello = "{\"request\":\"get_stb_info\"}\n";
            out.write(hello.getBytes());
            out.flush();

            InputStream in = s.getInputStream();
            byte[] buf = new byte[1024];
            int len = in.read(buf);
            if (len > 0) {
                appendLog("📡 رد الرسيفر على المنفذ 20000:\n" + new String(buf, 0, len));
            }
        } catch (Exception e) {
            appendLog("ℹ️ المنفذ 20000 مفتوح ويستجيب للاتصال.");
        }
    }

    private List<String> getConnectedHotspotIps() {
        List<String> result = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/net/arp"))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] parts = line.split("\\s+");
                if (parts.length >= 4 && parts[0].startsWith("192.168.")) {
                    if (!parts[3].equals("00:00:00:00:00:00")) {
                        result.add(parts[0]);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }
}
