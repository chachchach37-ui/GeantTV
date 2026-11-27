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

    private byte[] buildHeaderPacket(int cmdHigh, int cmdLow) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        for (int i = 0; i < 8; i++) bos.write(0x00);
        bos.write(0x2C);
        for (int i = 0; i < 12; i++) bos.write(0x00);
        bos.write(cmdHigh);
        bos.write(cmdLow);
        bos.write(0x00);
        bos.write(0x00);
        bos.write(0x45);
        bos.write(0x87);
        bos.write(0x00);
        bos.write(0x00);
        bos.write(0x00);
        bos.write(0x00);
        return xorCrypt(bos.toByteArray());
    }

    private void fetchChannelsFromStb(String ip) {
        connectBtn.setEnabled(false);
        channelNames.clear();
        adapter.notifyDataSetChanged();
        statusBar.setText("⏳ جاري فحص أوامر القنوات بالترويسة السحرية...");

        new Thread(() -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(ip, 20000), 2500);
                OutputStream out = socket.getOutputStream();
                InputStream in = socket.getInputStream();

                readStream(in, 600);

                int[] highBytes = {0x00, 0x00, 0x00, 0x00, 0x00, 0x03, 0x03, 0x03, 0x03, 0x04, 0x01, 0x02};
                int[] lowBytes  = {0x01, 0x02, 0x03, 0x04, 0x10, 0xE8, 0xE9, 0xEA, 0x4E, 0x00, 0x00, 0x00};

                boolean gotData = false;
                for (int i = 0; i < highBytes.length; i++) {
                    int h = highBytes[i];
                    int l = lowBytes[i];
                    out.write(buildHeaderPacket(h, l));
                    out.flush();

                    byte[] resp = xorCrypt(readStream(in, 450));
                    if (resp.length > 0) {
                        gotData = true;
                        final String cmdHex = String.format("%02X %02X", h, l);
                        final String text = cleanText(resp);
                        final String hex = toHex(resp, 40);
                        runOnUiThread(() -> {
                            channelNames.add("🎯 نجح الأمر [" + cmdHex + "] (" + resp.length + " بايت)");
                            if (!text.isEmpty()) channelNames.add("📺 النص: " + text);
                            channelNames.add("🔑 Hex: " + hex);
                            adapter.notifyDataSetChanged();
                        });
                    }
                }

                final boolean success = gotData;
                runOnUiThread(() -> {
                    statusBar.setText(success ? "✅ استجاب الرسيفر للترويسة السحرية!" : "⚠️ لم يستجب للأوامر؛ سنفحص تطبيق G-MScreen");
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
            Thread.sleep(40);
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
