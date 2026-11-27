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
import androidx.appcompat.app.AppCompatActivity;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private EditText ipInput;
    private Button connectBtn;
    private TextView statusBar;
    private ArrayAdapter<String> adapter;
    private final List<String> channelNames = new ArrayList<>();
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

        ipInput = new EditText(this);
        ipInput.setText("10.18.114.145");
        ipInput.setTextColor(Color.WHITE);
        ipInput.setBackgroundColor(Color.parseColor("#1F2937"));
        ipInput.setPadding(25, 20, 25, 20);
        ipInput.setInputType(InputType.TYPE_CLASS_PHONE);
        LinearLayout.LayoutParams ipParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ipParams.rightMargin = 15;
        ipInput.setLayoutParams(ipParams);
        connBar.addView(ipInput);

        connectBtn = new Button(this);
        connectBtn.setText("جلب القنوات");
        connectBtn.setBackgroundColor(Color.parseColor("#10B981"));
        connectBtn.setTextColor(Color.WHITE);
        connectBtn.setPadding(30, 20, 30, 20);
        connBar.addView(connectBtn);
        root.addView(connBar);

        statusBar = new TextView(this);
        statusBar.setText("جاهز للاتصال بالرسيفر...");
        statusBar.setTextColor(Color.parseColor("#9CA3AF"));
        statusBar.setPadding(10, 20, 10, 20);
        root.addView(statusBar);

        ListView channelListView = new ListView(this);
        channelListView.setBackgroundColor(Color.parseColor("#111827"));
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, channelNames);
        channelListView.setAdapter(adapter);
        root.addView(channelListView);

        setContentView(root);

        connectBtn.setOnClickListener(v -> {
            String ip = ipInput.getText().toString().trim();
            if (!ip.isEmpty()) fetchChannelsFromStb(ip);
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
        statusBar.setText("⏳ جاري إرسال أمر جلب القنوات لمعالج الرسيفر...");

        new Thread(() -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(ip, 20000), 2500);
                OutputStream out = socket.getOutputStream();
                InputStream in = socket.getInputStream();

                // قراءة حزمة الترحيب الأولى (108 بايت)
                byte[] helloRaw = readStream(in, 800);
                byte[] helloDec = xorCrypt(helloRaw);

                // حزمة أمر Sunplus G-MScreen الثنائية لطلب قائمة القنوات (Command 0x01 / 0x0010)
                // ترويسة 16 بايت بصيغة Little-Endian مشفرة بـ 0x5B
                byte[] sunplusCmd = new byte[]{
                    0x00, 0x00, 0x00, 0x10,
                    0x00, 0x00, 0x00, 0x01,
                    0x00, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00
                };
                out.write(xorCrypt(sunplusCmd));
                out.flush();

                byte[] resp1 = xorCrypt(readStream(in, 1500));

                // تجربة الصيغة الثانية لأمر جلب القنوات في Sunplus (Command 0x1001)
                if (resp1.length == 0) {
                    byte[] sunplusCmd2 = new byte[]{
                        0x10, 0x00, 0x00, 0x00,
                        0x01, 0x00, 0x00, 0x00,
                        0x00, 0x00, 0x00, 0x00,
                        0x00, 0x00, 0x00, 0x00
                    };
                    out.write(xorCrypt(sunplusCmd2));
                    out.flush();
                    resp1 = xorCrypt(readStream(in, 1500));
                }

                // تجربة صيغة JSON بدون ترويسة Start/End
                if (resp1.length == 0) {
                    String jsonCmd = "{\"request\":\"get_channel_list\",\"start\":0,\"end\":100}\n";
                    out.write(xorCrypt(jsonCmd.getBytes(StandardCharsets.UTF_8)));
                    out.flush();
                    resp1 = xorCrypt(readStream(in, 1500));
                }

                final byte[] finalResp = resp1;
                final String hexHello = toHex(helloDec, 32);
                final String hexResp = toHex(finalResp, 48);
                final String textResp = cleanText(finalResp);

                runOnUiThread(() -> {
                    if (finalResp.length > 0) {
                        channelNames.add("✅ استجاب الرسيفر بـ " + finalResp.length + " بايت!");
                        if (!textResp.isEmpty()) channelNames.add("📺 القنوات/النص: " + textResp);
                        channelNames.add("🔑 Hex الرد: " + hexResp);
                        statusBar.setText("✅ وصل رد القنوات من الرسيفر!");
                    } else {
                        channelNames.add("⚠️ الرسيفر أرسل الترحيب فقط (" + helloDec.length + " بايت)");
                        channelNames.add("🔑 بصمة الترحيب: " + hexHello);
                        statusBar.setText("⚠️ نحتاج لمعرفة رقم الأمر من بصمة الترحيب");
                    }
                    adapter.notifyDataSetChanged();
                    connectBtn.setEnabled(true);
                });

            } catch (Exception e) {
                runOnUiThread(() -> {
                    statusBar.setText("❌ خطأ: " + e.getMessage());
                    connectBtn.setEnabled(true);
                });
            }
        }).start();
    }

    private byte[] readStream(InputStream in, int ms) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            while (in.available() > 0) {
                int b = in.read();
                if (b != -1) out.write(b);
            }
            Thread.sleep(50);
        }
        return out.toByteArray();
    }

    private String cleanText(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            int c = b & 0xFF;
            if ((c >= 32 && c <= 126) || c >= 160) sb.append((char) c);
            else if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' ') sb.append(' ');
        }
        return sb.toString().trim();
    }

    private String toHex(byte[] bytes, int max) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(bytes.length, max); i++) {
            sb.append(String.format("%02X ", bytes[i]));
        }
        return sb.toString().trim();
    }
}
