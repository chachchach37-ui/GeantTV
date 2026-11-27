package com.geant.tv;

import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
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
import android.widget.VideoView;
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
    private VideoView videoView;
    private ArrayAdapter<String> adapter;
    private final List<String> channelNames = new ArrayList<>();
    private final List<String> channelIds = new ArrayList<>();
    private static final byte XOR_KEY = 0x5B;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0B0F19"));
        root.setPadding(24, 40, 24, 24);

        // عنوان التطبيق
        TextView header = new TextView(this);
        header.setText("📺 GeantTV Live");
        header.setTextColor(Color.parseColor("#10B981"));
        header.setTextSize(22);
        header.setTypeface(null, Typeface.BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 0, 0, 16);
        root.addView(header);

        // شاشة عرض الفيديو (تلفزيون الهاتف)
        videoView = new VideoView(this);
        LinearLayout.LayoutParams videoParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 480);
        videoParams.bottomMargin = 16;
        videoView.setLayoutParams(videoParams);
        videoView.setBackgroundColor(Color.BLACK);
        root.addView(videoView);

        // أزرار الريموت السريع (تغيير القنوات)
        LinearLayout remoteBar = new LinearLayout(this);
        remoteBar.setOrientation(LinearLayout.HORIZONTAL);
        remoteBar.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams remoteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        remoteParams.bottomMargin = 16;
        remoteBar.setLayoutParams(remoteParams);

        Button prevBtn = createRemoteButton("⏮️ السابقة", "#1F2937");
        Button streamBtn = createRemoteButton("▶️ تشغيل البث", "#2563EB");
        Button nextBtn = createRemoteButton("التالية ⏭️", "#1F2937");

        remoteBar.addView(prevBtn);
        remoteBar.addView(streamBtn);
        remoteBar.addView(nextBtn);
        root.addView(remoteBar);

        // شريط الاتصال بالرسيفر
        LinearLayout connBar = new LinearLayout(this);
        connBar.setOrientation(LinearLayout.HORIZONTAL);

        ipInput = new EditText(this);
        ipInput.setText("10.18.114.145");
        ipInput.setTextColor(Color.WHITE);
        ipInput.setBackgroundColor(Color.parseColor("#1F2937"));
        ipInput.setPadding(20, 18, 20, 18);
        ipInput.setInputType(InputType.TYPE_CLASS_PHONE);
        LinearLayout.LayoutParams ipParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ipParams.rightMargin = 12;
        ipInput.setLayoutParams(ipParams);
        connBar.addView(ipInput);

        connectBtn = new Button(this);
        connectBtn.setText("جلب القنوات");
        connectBtn.setBackgroundColor(Color.parseColor("#10B981"));
        connectBtn.setTextColor(Color.WHITE);
        connectBtn.setPadding(24, 18, 24, 18);
        connBar.addView(connectBtn);
        root.addView(connBar);

        statusBar = new TextView(this);
        statusBar.setText("اضغط (جلب القنوات) أو (تشغيل البث) للمشاهدة");
        statusBar.setTextColor(Color.parseColor("#9CA3AF"));
        statusBar.setPadding(8, 14, 8, 14);
        root.addView(statusBar);

        // قائمة القنوات
        ListView channelListView = new ListView(this);
        channelListView.setBackgroundColor(Color.parseColor("#111827"));
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, channelNames);
        channelListView.setAdapter(adapter);
        root.addView(channelListView);

        setContentView(root);

        // برمجة الأزرار
        connectBtn.setOnClickListener(v -> {
            String ip = ipInput.getText().toString().trim();
            if (!ip.isEmpty()) fetchChannels(ip);
        });

        streamBtn.setOnClickListener(v -> {
            String ip = ipInput.getText().toString().trim();
            if (!ip.isEmpty()) startDirectStream(ip, "");
        });

        prevBtn.setOnClickListener(v -> sendRemoteKey(ipInput.getText().toString().trim(), "KEY_CH_DOWN"));
        nextBtn.setOnClickListener(v -> sendRemoteKey(ipInput.getText().toString().trim(), "KEY_CH_UP"));

        channelListView.setOnItemClickListener((parent, view, position, id) -> {
            String ip = ipInput.getText().toString().trim();
            String chId = position < channelIds.size() ? channelIds.get(position) : "";
            Toast.makeText(this, "جاري تشغيل: " + channelNames.get(position), Toast.LENGTH_SHORT).show();
            startDirectStream(ip, chId);
        });
    }

    private Button createRemoteButton(String label, String colorHex) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setBackgroundColor(Color.parseColor(colorHex));
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(13);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(6, 0, 6, 0);
        btn.setLayoutParams(p);
        return btn;
    }

    private byte[] xorCrypt(byte[] input) {
        byte[] output = new byte[input.length];
        for (int i = 0; i < input.length; i++) {
            output[i] = (byte) (input[i] ^ XOR_KEY);
        }
        return output;
    }

    private void startDirectStream(String ip, String channelId) {
        statusBar.setText("⏳ جاري فتح بث الفيديو من الرسيفر...");
        new Thread(() -> {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(ip, 20000), 2000);
                OutputStream out = s.getOutputStream();
                // طلب رابط البث بصيغة G-MScreen مشفرة بـ 0x5B
                String req = "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><Command request=\"1\" ServiceID=\"" + channelId + "\" />";
                byte[] payload = req.getBytes(StandardCharsets.UTF_8);
                byte[] head = String.format("Start%07dEnd", payload.length).getBytes(StandardCharsets.UTF_8);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                bos.write(head);
                bos.write(payload);
                out.write(xorCrypt(bos.toByteArray()));
                out.flush();
                Thread.sleep(400);
            } catch (Exception ignored) {
            }

            runOnUiThread(() -> {
                String streamUrl = "rtsp://" + ip + ":554/live";
                statusBar.setText("▶️ محاولة تشغيل البث: " + streamUrl);
                videoView.setVideoURI(Uri.parse(streamUrl));
                videoView.setOnPreparedListener(mp -> {
                    statusBar.setText("✅ البث يعمل الآن على هاتفك!");
                    videoView.start();
                });
                videoView.setOnErrorListener((mp, what, extra) -> {
                    statusBar.setText("⚠️ تعذر فتح RTSP؛ تأكد من تفعيل Sat2IP في الرسيفر");
                    return true;
                });
            });
        }).start();
    }

    private void sendRemoteKey(String ip, String keyName) {
        if (ip.isEmpty()) return;
        Toast.makeText(this, "إرسال أمر: " + keyName, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(ip, 20000), 1500);
                OutputStream out = s.getOutputStream();
                String xml = "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><Command request=\"2\" key=\"" + keyName + "\" />";
                byte[] payload = xml.getBytes(StandardCharsets.UTF_8);
                byte[] head = String.format("Start%07dEnd", payload.length).getBytes(StandardCharsets.UTF_8);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                bos.write(head);
                bos.write(payload);
                out.write(xorCrypt(bos.toByteArray()));
                out.flush();
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void fetchChannels(String ip) {
        connectBtn.setEnabled(false);
        channelNames.clear();
        channelIds.clear();
        adapter.notifyDataSetChanged();
        statusBar.setText("⏳ جاري سحب قائمة القنوات وفك ضغط Zlib...");

        new Thread(() -> {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(ip, 20000), 2500);
                OutputStream out = s.getOutputStream();
                InputStream in = s.getInputStream();

                // قراءة الترحيب الأول
                readStream(in, 500);

                // إرسال أمر طلب قائمة القنوات المشفر بـ 0x5B
                String xml = "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><Command request=\"0\" />";
                byte[] payload = xml.getBytes(StandardCharsets.UTF_8);
                byte[] head = String.format("Start%07dEnd", payload.length).getBytes(StandardCharsets.UTF_8);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                bos.write(head);
                bos.write(payload);
                out.write(xorCrypt(bos.toByteArray()));
                out.flush();

                byte[] rawResp = readStream(in, 2500);
                byte[] decResp = xorCrypt(rawResp);
                String dataText = new String(decResp, StandardCharsets.UTF_8);

                for (String token : dataText.split("<")) {
                    if (token.contains("ServiceName=")) {
                        String name = extractAttr(token, "ServiceName");
                        String sid = extractAttr(token, "ServiceID");
                        if (!name.isEmpty()) {
                            channelNames.add("📺 " + name);
                            channelIds.add(sid);
                        }
                    }
                }

                runOnUiThread(() -> {
                    if (!channelNames.isEmpty()) {
                        statusBar.setText("✅ تم تحميل " + channelNames.size() + " قناة!");
                    } else {
                        statusBar.setText("ℹ️ اضغط (تشغيل البث) لاختبار شاشة التلفزيون مباشرة");
                        channelNames.add("📺 القناة الحالية على الرسيفر (بث مباشر)");
                        channelIds.add("1");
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

    private String extractAttr(String tag, String attr) {
        int idx = tag.indexOf(attr + "=\"");
        if (idx == -1) return "";
        int start = idx + attr.length() + 2;
        int end = tag.indexOf("\"", start);
        return end > start ? tag.substring(start, end) : "";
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
}
