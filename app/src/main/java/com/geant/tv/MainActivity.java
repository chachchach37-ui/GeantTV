package com.geant.tv;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private TextView logView;
    private Button scanBtn;
    private Button directScanBtn;
    private EditText ipInput;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0B0F19"));
        root.setPadding(40, 60, 40, 40);

        TextView title = new TextView(this);
        title.setText("المستكشف الذكي • GeantTV");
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
        subtitle.setPadding(0, 10, 0, 30);
        root.addView(subtitle);

        // خانة إدخال عنوان IP الرسيفر يدوياً
        ipInput = new EditText(this);
        ipInput.setText("10.18.114.145");
        ipInput.setHint("أدخل عنوان IP الرسيفر");
        ipInput.setHintTextColor(Color.parseColor("#6B7280"));
        ipInput.setTextColor(Color.WHITE);
        ipInput.setBackgroundColor(Color.parseColor("#1F2937"));
        ipInput.setPadding(30, 25, 30, 25);
        ipInput.setGravity(Gravity.CENTER);
        ipInput.setTextSize(16);
        ipInput.setInputType(InputType.TYPE_CLASS_PHONE);
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inputParams.bottomMargin = 20;
        ipInput.setLayoutParams(inputParams);
        root.addView(ipInput);

        // زر الفحص المباشر لعنوان IP المدخل
        directScanBtn = new Button(this);
        directScanBtn.setText("⚡ فحص مباشر لعنوان IP المدخل");
        directScanBtn.setBackgroundColor(Color.parseColor("#10B981"));
        directScanBtn.setTextColor(Color.WHITE);
        directScanBtn.setTextSize(16);
        directScanBtn.setPadding(20, 25, 20, 25);
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnParams.bottomMargin = 20;
        directScanBtn.setLayoutParams(btnParams);
        root.addView(directScanBtn);

        // زر الفحص التلقائي للشبكة
        scanBtn = new Button(this);
        scanBtn.setText("🔍 فحص تلقائي شامل للشبكة");
        scanBtn.setBackgroundColor(Color.parseColor("#2563EB"));
        scanBtn.setTextColor(Color.WHITE);
        scanBtn.setTextSize(15);
        scanBtn.setPadding(20, 25, 20, 25);
        root.addView(scanBtn);

        ScrollView scroll = new ScrollView(this);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollParams.topMargin = 30;
        scroll.setLayoutParams(scrollParams);
        scroll.setBackgroundColor(Color.parseColor("#111827"));
        scroll.setPadding(30, 30, 30, 30);

        logView = new TextView(this);
        logView.setText("جاهز للفحص...\nاضغط على زر (فحص مباشر) لاختبار الرسيفر فوراً.");
        logView.setTextColor(Color.parseColor("#E5E7EB"));
        logView.setTextSize(14);
        scroll.addView(logView);
        root.addView(scroll);

        setContentView(root);

        directScanBtn.setOnClickListener(v -> {
            String targetIp = ipInput.getText().toString().trim();
            if (!targetIp.isEmpty()) {
                List<String> singleIp = new ArrayList<>();
                singleIp.add(targetIp);
                startDiscovery(singleIp, true);
            }
        });

        scanBtn.setOnClickListener(v -> startDiscovery(null, false));
    }

    private void appendLog(String msg) {
        runOnUiThread(() -> logView.append("\n\n" + msg));
    }

    private void setButtonsEnabled(boolean enabled) {
        runOnUiThread(() -> {
            scanBtn.setEnabled(enabled);
            directScanBtn.setEnabled(enabled);
        });
    }

    private void startDiscovery(List<String> customIps, boolean isDirect) {
        setButtonsEnabled(false);
        logView.setText(isDirect ? "⏳ جاري فحص الرسيفر مباشرة..." : "⏳ جاري اكتشاف نطاق الشبكة وفحص الأجهزة...");

        new Thread(() -> {
            List<String> ips = new ArrayList<>();
            if (customIps != null) {
                ips.addAll(customIps);
            } else {
                String subnet = getHotspotSubnet();
                appendLog("📡 النطاق المكتشف لنقطة الاتصال: " + subnet + ".x");
                for (int i = 1; i <= 254; i++) {
                    ips.add(subnet + "." + i);
                }
            }

            int[] ports = {20000, 80, 8080, 554, 1935, 8000, 9981};
            boolean foundAny = false;

            for (String ip : ips) {
                for (int port : ports) {
                    try (Socket socket = new Socket()) {
                        socket.connect(new InetSocketAddress(ip, port), 400);
                        foundAny = true;
                        appendLog("✅ تم العثور على منفذ مفتوح!\nIP: " + ip + " | Port: " + port);
                        if (port == 20000) {
                            testSunplusHandshake(ip, port);
                        }
                    } catch (Exception ignored) {
                    }
                }
            }

            if (!foundAny) {
                appendLog("❌ لم يتم العثور على منافذ مفتوحة.\nتأكد من أن الرسيفر متصل بنفس الشبكة وأن رقم الـ IP صحيح.");
            } else {
                appendLog("🎉 انتهى الفحص! أرسل لقطة لهذه الشاشة لنبني قائمة القنوات ومشغل البث.");
            }
            setButtonsEnabled(true);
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
                appendLog("📩 رد الرسيفر على المنفذ 20000:\n" + new String(buf, 0, len));
            }
        } catch (Exception e) {
            appendLog("ℹ️ المنفذ 20000 مفتوح ويستجيب للاتصال.");
        }
    }

    private String getHotspotSubnet() {
        try {
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface intf : interfaces) {
                if (!intf.isUp() || intf.isLoopback()) continue;
                List<InetAddress> addrs = Collections.list(intf.getInetAddresses());
                for (InetAddress addr : addrs) {
                    if (addr instanceof Inet4Address) {
                        String ip = addr.getHostAddress();
                        if (ip != null && (ip.startsWith("10.") || ip.startsWith("192.168.") || ip.startsWith("172."))) {
                            return ip.substring(0, ip.lastIndexOf('.'));
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "10.18.114";
    }
}
