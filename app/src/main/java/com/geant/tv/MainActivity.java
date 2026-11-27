package com.geant.tv;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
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
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Inflater;

public class MainActivity extends AppCompatActivity {

    private EditText ipInput;
    private Button connectBtn;
    private TextView statusBar;
    private ListView channelListView;
    private ArrayAdapter<String> adapter;
    private List<String> channelNames = new ArrayList<>();

    // مفتاح التشفير المكتشف من رسيفر GN-M4 MINI EVO
    private static final byte XOR_KEY = 0x5B;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0B0F19"));
        root.setPadding(30, 50, 30, 30);

        TextView header = new TextView(this);
        header.setText("📺 GeantTV Live");
        header.setTextColor(Color.parseColor("#10B981"));
        header.setTextSize(24);
        header.setTypeface(null, Typeface.BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 0, 0, 25);
        root.addView(header);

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

        statusBar = new TextView(this);
        statusBar.setText("جاهز للاتصال بالرسيفر...");
        statusBar.setTextColor(Color.parseColor("#9CA3AF"));
        statusBar.setTextSize(13);
        statusBar.setPadding(10, 20, 10, 20);
        root.addView(statusBar);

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
            Toast.makeText(this, "تم اختيار: " + selected, Toast.LENGTH_SHORT).show();
        });
    }

    private void updateStatus(String text, String colorHex) {
        runOnUiThread(() -> {
            statusBar.setText(text);
            statusBar.setTextColor(Color.parseColor(colorHex));
        });
    }

    private byte[] xorCrypt(byte[] input) {
        byte[] output = new byte[input.length];
        for (int i = 0; i < input.length; i++) {
            output[i] = (byte) (input[i] ^ XOR_KEY);
        }
        return output;
    }

    private void fetchChannelsFromStb(String ip) {
        connectBtn.setEnabled(false);
        channelNames.clear();
        adapter.notifyDataSetChanged();
        updateStatus("⏳ جاري فك التشفير وطلب القنوات من الرسيفر...", "#FBBF24");

        new Thread(() -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(ip, 20000), 2000);
                socket.setSoTimeout(3000);

                OutputStream out = socket.getOutputStream();
                InputStream in = socket.getInputStream();

                // 1. قراءة حزمة الترحيب الأولى (108 بايت) وفك تشفيرها
                Thread.sleep(300);
                byte[] handshakeRaw = readAvailable(in, 800);
                String handshakeDecoded = "";
                if (handshakeRaw.length > 0) {
                    byte[] dec = xorCrypt(handshakeRaw);
                    handshakeDecoded = extractReadableText(dec);
                }

                // 2. إرسال أمر طلب قائمة القنوات بصيغة G-MScreen مشفرة بـ XOR 0x5B
                String xmlCmd = "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><Command request=\"0\" />";
                byte[] payload = xmlCmd.getBytes(StandardCharsets.UTF_8);
                String header = String.format("Start%07dEnd", payload.length);
                byte[] fullPacket = new byte[header.length() + payload.length];
                System.arraycopy(header.getBytes(StandardCharsets.UTF_8), 0, fullPacket, 0, header.length());
                System.arraycopy(payload, 0, fullPacket, header.length(), payload.length);

                out.write(xorCrypt(fullPacket));
                out.flush();

                // 3. استقبال الرد وفك تشفيره
                byte[] responseRaw = readAvailable(in, 2500);
                byte[] responseDecrypted = xorCrypt(responseRaw);

                final String finalInfo = handshakeDecoded;
                parseDecryptedData(responseDecrypted, finalInfo);

            } catch (Exception e) {
                updateStatus("❌ خطأ في الاتصال: " + e.getMessage(), "#EF4444");
            } finally {
                runOnUiThread(() -> connectBtn.setEnabled(true));
            }
        }).start();
    }

    private byte[] readAvailable(InputStream in, int waitMs) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int size = 4096;
byte[] data = new byte[size];
        
        long start = System.currentTimeMillis();
        while (System.currentTimeMillis() - start < waitMs) {
            if (in.available() > 0) {
                int n = in.read(data, 0, data.length);
                if (n == -1) break;
                buffer.write(data, 0, n);
            } else {
                Thread.sleep(80);
            }
        }
        return buffer.toByteArray();
    }

    private String extractReadableText(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            int c = b & 0xFF;
            if ((c >= 32 && c <= 126) || c >= 160) {
                sb.append((char) c);
            } else if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' ') {
                sb.append(' ');
            }
        }
        return sb.toString().trim();
    }

    private void parseDecryptedData(byte[] decrypted, String stbInfo) {
        String decompressed = tryZlibDecompress(decrypted);
        String text = (decompressed != null) ? decompressed : new String(decrypted, StandardCharsets.UTF_8);
        String readable = extractReadableText(decrypted);

        List<String> extracted = new ArrayList<>();
        String[] parts = text.split("[<>\\n]");
        for (String p : parts) {
            if (p.contains("ServiceName=") || p.contains("ProgramName=") || p.contains("Name=")) {
                extracted.add("📺 " + p.trim());
            }
        }

        runOnUiThread(() -> {
            if (!stbInfo.isEmpty()) {
                channelNames.add("📡 الرسيفر: " + stbInfo);
            }
            if (!extracted.isEmpty()) {
                channelNames.addAll(extracted);
                updateStatus("✅ تم فك التشفير وجلب " + extracted.size() + " قناة!", "#10B981");
            } else {
                channelNames.add("🔓 بعد فك التشفير (" + decrypted.length + " بايت):");
                channelNames.add(readable.isEmpty() ? "لم يصل رد إضافي بعد الترحيب" : readable.substring(0, Math.min(readable.length(), 250)));
                updateStatus("🔓 تم فك التشفير بنجاح! أرسل لقطة شاشة", "#10B981");
            }
            adapter.notifyDataSetChanged();
        });
    }

    private String tryZlibDecompress(byte[] data) {
        try {
            for (int offset = 0; offset < Math.min(data.length, 40); offset++) {
                if ((data[offset] & 0xFF) == 0x78) {
                    Inflater inflater = new Inflater();
                    inflater.setInput(data, offset, data.length - offset);
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    int bufSize = 4096;
byte[] buf = new byte[bufSize];
                    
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
}
