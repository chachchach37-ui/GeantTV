package com.geant.tv;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.Inflater;

public class MainActivity extends AppCompatActivity {

    private EditText ipInput;
    private Button connectBtn;
    private TextView statusBar;
    private ListView channelListView;
    private ArrayAdapter<String> adapter;
    private List<String> channelNames = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0B0F19"));
        root.setPadding(30, 50, 30, 30);

        // رأس التطبيق
        TextView header = new TextView(this);
        header.setText("📺 GeantTV Live");
        header.setTextColor(Color.parseColor("#10B981"));
        header.setTextSize(24);
        header.setTypeface(null, Typeface.BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 0, 0, 25);
        root.addView(header);

        // شريط الاتصال
        LinearLayout connBar = new LinearLayout(this);
        connBar.setOrientation(LinearLayout.HORIZONTAL);
        connBar.setGravity(Gravity.CENTER_VERTICAL);

        ipInput = new EditText(this);
        ipInput.setText("10.18.114.145");
        ipInput.setHint("IP الرسيفر");
        ipInput.setTextColor(Color.WHITE);
        ipInput.setBackgroundColor(Color.parseColor("#1F2937"));
        ipInput.setPadding(25, 20, 25, 20);
        ipInput.setTextSize(15);
        ipInput.setInputType(InputType.TYPE_CLASS_PHONE);
        LinearLayout.LayoutParams ipParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ipParams.rightMargin = 15;
        ipInput.setLayoutParams(ipParams);
        connBar.addView(ipInput);

        connectBtn = new Button(this);
        connectBtn.setText("جلب القنوات");
        connectBtn.setBackgroundColor(Color.parseColor("#10B981"));
        connectBtn.setTextColor(Color.WHITE);
        connectBtn.setTypeface(null, Typeface.BOLD);
        connectBtn.setPadding(30, 20, 30, 20);
        connBar.addView(connectBtn);

        root.addView(connBar);

        // شريط الحالة
        statusBar = new TextView(this);
        statusBar.setText("جاهز للاتصال بالرسيفر...");
        statusBar.setTextColor(Color.parseColor("#9CA3AF"));
        statusBar.setTextSize(13);
        statusBar.setPadding(10, 20, 10, 20);
        root.addView(statusBar);

        // قائمة القنوات
        channelListView = new ListView(this);
        channelListView.setBackgroundColor(Color.parseColor("#111827"));
        channelListView.setDividerHeight(2);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, channelNames);
        channelListView.setAdapter(adapter);
        root.addView(channelListView);

        setContentView(root);

        connectBtn.setOnClickListener(v -> {
            String ip = ipInput.getText().toString().trim();
            if (!ip.isEmpty()) {
                fetchChannelsFromStb(ip);
            }
        });

        channelListView.setOnItemClickListener((parent, view, position, id) -> {
            String selected = channelNames.get(position);
            Toast.makeText(this, "جاري طلب تشغيل: " + selected, Toast.LENGTH_SHORT).show();
        });
    }

    private void updateStatus(String text, String colorHex) {
        runOnUiThread(() -> {
            statusBar.setText(text);
            statusBar.setTextColor(Color.parseColor(colorHex));
        });
    }

    private void fetchChannelsFromStb(String ip) {
        connectBtn.setEnabled(false);
        channelNames.clear();
        adapter.notifyDataSetChanged();
        updateStatus("⏳ جاري الاتصال بالرسيفر وسحب قائمة القنوات...", "#FBBF24");

        new Thread(() -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(ip, 20000), 2000);
                socket.setSoTimeout(3000);

                OutputStream out = socket.getOutputStream();
                InputStream in = socket.getInputStream();

                // حزمة طلب قائمة القنوات القياسية لبروتوكول G-MScreen / Sunplus
                String xmlCmd = "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><Command request=\"0\" />";
                byte[] payload = xmlCmd.getBytes(StandardCharsets.UTF_8);
                String header = String.format("Start%07dEnd", payload.length);

                out.write(header.getBytes(StandardCharsets.UTF_8));
                out.write(payload);
                out.flush();

                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] data = new byte[4096];
                
                int nRead;
                long startTime = System.currentTimeMillis();

                while (System.currentTimeMillis() - startTime < 2500) {
                    if (in.available() > 0) {
                        nRead = in.read(data, 0, data.length);
                        if (nRead == -1) break;
                        buffer.write(data, 0, nRead);
                    } else {
                        Thread.sleep(100);
                    }
                }

                byte[] rawResponse = buffer.toByteArray();
                if (rawResponse.length == 0) {
                    updateStatus("⚠️ اتصل بالمنفذ 20000 لكن الرسيفر لم يرسل بيانات.", "#EF4444");
                } else {
                    parseStbResponse(rawResponse);
                }

            } catch (Exception e) {
                updateStatus("❌ فشل الاتصال: " + e.getMessage(), "#EF4444");
            } finally {
                runOnUiThread(() -> connectBtn.setEnabled(true));
            }
        }).start();
    }

    private void parseStbResponse(byte[] raw) {
        String asText = new String(raw, StandardCharsets.UTF_8);
        StringBuilder hexPreview = new StringBuilder();
        for (int i = 0; i < Math.min(raw.length, 40); i++) {
            hexPreview.append(String.format("%02X ", raw[i]));
        }

        // محاولة فك الضغط إذا كانت البيانات مضغوطة بـ Zlib
        String decompressed = tryZlibDecompress(raw);
        String contentToParse = (decompressed != null) ? decompressed : asText;

        List<String> extracted = new ArrayList<>();
        // البحث عن أسماء القنوات داخل وسوم XML أو JSON إن وجدت
        String[] lines = contentToParse.split("[<>\\n]");
        for (String line : lines) {
            if (line.contains("ServiceName=") || line.contains("channel_name")) {
                extracted.add("📺 " + line.trim());
            }
        }

        runOnUiThread(() -> {
            if (!extracted.isEmpty()) {
                channelNames.addAll(extracted);
                updateStatus("✅ تم جلب " + extracted.size() + " قناة بنجاح!", "#10B981");
            } else {
                channelNames.add("📦 تم استلام " + raw.length + " بايت من الرسيفر");
                channelNames.add("🔑 البصمة السداسية (Hex): " + hexPreview.toString());
                channelNames.add("📄 النص المستلم: " + contentToParse.substring(0, Math.min(contentToParse.length(), 120)));
                updateStatus("⚠️ تم الاستلام، أرسل لقطة شاشة لنضبط فك التشفير", "#FBBF24");
            }
            adapter.notifyDataSetChanged();
        });
    }

    private String tryZlibDecompress(byte[] data) {
        try {
            // تخطي الترويسة الأولى إن وجدت
            for (int offset = 0; offset < Math.min(data.length, 32); offset++) {
                if ((data[offset] & 0xFF) == 0x78) {
                    Inflater inflater = new Inflater();
                    inflater.setInput(data, offset, data.length - offset);
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    
                    while (!inflater.finished()) {
                        int count = inflater.inflate(buf);
                        if (count == 0) break;
                        out.write(buf, 0, count);
                    }
                    inflater.end();
                    if (out.size() > 0) return out.toString("UTF-8");
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
