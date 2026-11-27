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
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONObject;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.util.VLCVideoLayout;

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
    private VLCVideoLayout videoLayout;
    private LibVLC libVLC;
    private MediaPlayer mediaPlayer;

    private ArrayAdapter<String> adapter;
    private final List<String> channelNames = new ArrayList<>();
    private final List<String> channelIds = new ArrayList<>();
    private int currentChannelIndex = 0;

    private Socket controlSocket;
    private OutputStream controlOut;
    private InputStream controlIn;
    private volatile boolean isConnected = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ArrayList<String> vlcOptions = new ArrayList<>();
        vlcOptions.add("--network-caching=300");
        vlcOptions.add("--live-caching=300");
        vlcOptions.add("--http-user-agent=AppleCoreMedia/1.0.0.9A405");
        libVLC = new LibVLC(this, vlcOptions);
        mediaPlayer = new MediaPlayer(libVLC);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0B0F19"));
        root.setPadding(24, 32, 24, 24);

        TextView header = new TextView(this);
        header.setText("📺 GeantTV Live (GN-M4 EVO)");
        header.setTextColor(Color.parseColor("#10B981"));
        header.setTextSize(18);
        header.setTypeface(null, Typeface.BOLD);
        header.setGravity(Gravity.CENTER);
        header.setPadding(0, 0, 0, 12);
        root.addView(header);

        // حاوية ثابتة الارتفاع لشاشة الفيديو (32% من الشاشة) حتى لا تغطي الأزرار
        FrameLayout videoContainer = new FrameLayout(this);
        videoContainer.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams containerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.35f);
        containerParams.bottomMargin = 12;
        videoContainer.setLayoutParams(containerParams);

        videoLayout = new VLCVideoLayout(this);
        videoLayout.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        videoContainer.addView(videoLayout);
        root.addView(videoContainer);
        mediaPlayer.attachViews(videoLayout, null, false, false);

        // أزرار الريموت السريع
        LinearLayout remoteBar = new LinearLayout(this);
        remoteBar.setOrientation(LinearLayout.HORIZONTAL);
        remoteBar.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams remoteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        remoteParams.bottomMargin = 12;
        remoteBar.setLayoutParams(remoteParams);

        Button prevBtn = createRemoteButton("⏮ السابقة", "#1F2937");
        Button streamBtn = createRemoteButton("▶ تشغيل البث", "#2563EB");
        Button nextBtn = createRemoteButton("التالية ⏭", "#1F2937");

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
        ipInput.setPadding(20, 16, 20, 16);
        ipInput.setInputType(InputType.TYPE_CLASS_PHONE);
        LinearLayout.LayoutParams ipParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ipParams.rightMargin = 12;
        ipInput.setLayoutParams(ipParams);
        connBar.addView(ipInput);

        connectBtn = new Button(this);
        connectBtn.setText("اتصال وجلب القنوات");
        connectBtn.setBackgroundColor(Color.parseColor("#10B981"));
        connectBtn.setTextColor(Color.WHITE);
        connectBtn.setPadding(20, 16, 20, 16);
        connBar.addView(connectBtn);
        root.addView(connBar);

        statusBar = new TextView(this);
        statusBar.setText("اضغط (اتصال وجلب القنوات) للربط مع الرسيفر");
        statusBar.setTextColor(Color.parseColor("#9CA3AF"));
        statusBar.setPadding(0, 10, 0, 10);
        root.addView(statusBar);

        // قائمة القنوات تأخذ بقية المساحة السفلية (65%)
        ListView channelListView = new ListView(this);
        channelListView.setBackgroundColor(Color.parseColor("#111827"));
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.65f);
        channelListView.setLayoutParams(listParams);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, channelNames);
        channelListView.setAdapter(adapter);
        root.addView(channelListView);

        setContentView(root);

        connectBtn.setOnClickListener(v -> {
            String ip = ipInput.getText().toString().trim();
            if (!ip.isEmpty()) connectAndFetchChannels(ip);
        });

        streamBtn.setOnClickListener(v -> {
            String ip = ipInput.getText().toString().trim();
            if (!ip.isEmpty()) {
                String targetId = !channelIds.isEmpty() ? channelIds.get(currentChannelIndex) : "00000004800008";
                switchAndPlayChannel(ip, targetId, "1000");
            }
        });

        prevBtn.setOnClickListener(v -> {
            if (!channelIds.isEmpty()) {
                currentChannelIndex = (currentChannelIndex - 1 + channelIds.size()) % channelIds.size();
                switchAndPlayChannel(ipInput.getText().toString().trim(), channelIds.get(currentChannelIndex), "1009");
            }
        });

        nextBtn.setOnClickListener(v -> {
            if (!channelIds.isEmpty()) {
                currentChannelIndex = (currentChannelIndex + 1) % channelIds.size();
                switchAndPlayChannel(ipInput.getText().toString().trim(), channelIds.get(currentChannelIndex), "1009");
            }
        });

        channelListView.setOnItemClickListener((parent, view, position, id) -> {
            currentChannelIndex = position;
            String ip = ipInput.getText().toString().trim();
            String chId = channelIds.get(position);
            Toast.makeText(this, "جاري تشغيل: " + channelNames.get(position), Toast.LENGTH_SHORT).show();
            switchAndPlayChannel(ip, chId, "1009");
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

    private synchronized void sendPacket(String payloadStr) throws Exception {
        if (controlOut == null) return;
        byte[] payload = payloadStr.getBytes(StandardCharsets.UTF_8);
        String header = String.format("Start%07dEnd", payload.length);
        controlOut.write(header.getBytes(StandardCharsets.UTF_8));
        controlOut.write(payload);
        controlOut.flush();
    }

    private String decompressGCDH(byte[] raw) {
        try {
            int offset = 0;
            for (int i = 0; i < raw.length - 1; i++) {
                if ((raw[i] & 0xFF) == 0x78 && ((raw[i + 1] & 0xFF) == 0x9C || (raw[i + 1] & 0xFF) == 0xDA || (raw[i + 1] & 0xFF) == 0x01)) {
                    offset = i;
                    break;
                }
            }
            Inflater inflater = new Inflater();
            inflater.setInput(raw, offset, raw.length - offset);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            while (!inflater.finished()) {
                int count = inflater.inflate(buffer);
                if (count == 0) break;
                baos.write(buffer, 0, count);
            }
            inflater.end();
            return baos.toString(StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return new String(raw, StandardCharsets.UTF_8);
        }
    }

    private void connectAndFetchChannels(String ip) {
        connectBtn.setEnabled(false);
        channelNames.clear();
        channelIds.clear();
        adapter.notifyDataSetChanged();
        statusBar.setText("⏳ جاري المصادقة وجلب القنوات من الرسيفر...");

        new Thread(() -> {
            try {
                if (controlSocket != null && !controlSocket.isClosed()) {
                    controlSocket.close();
                }
                controlSocket = new Socket();
                controlSocket.connect(new InetSocketAddress(ip, 20000), 3000);
                controlOut = controlSocket.getOutputStream();
                controlIn = controlSocket.getInputStream();
                isConnected = true;

                String authXml = "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>" +
                        "<Command request=\"998\"><data>2201117SG</data>" +
                        "<uuid>25f9e4ca-d4ad-4959-82bf-217984db9b6c-02:00:00:00:00:00</uuid></Command>";
                sendPacket(authXml);
                readStream(controlIn, 500);

                sendPacket("{\"request\":\"1012\"}");
                readStream(controlIn, 400);

                sendPacket("{\"request\":\"20\"}");
                byte[] rawChannels = readStream(controlIn, 1500);
                String jsonStr = decompressGCDH(rawChannels);

                parseChannelsFromJson(jsonStr);

                if (channelNames.isEmpty()) {
                    sendPacket("{\"request\":\"3\"}");
                    byte[] rawAlt = readStream(controlIn, 1200);
                    parseChannelsFromJson(decompressGCDH(rawAlt));
                }

                startHeartbeatThread();

                runOnUiThread(() -> {
                    if (!channelNames.isEmpty()) {
                        statusBar.setText("✅ متصل بـ GN-M4 MINI EVO (" + channelNames.size() + " قناة)");
                    } else {
                        statusBar.setText("✅ متصل! أضفنا القناة الافتراضية للتشغيل المباشر");
                        channelNames.add("📺 القناة الحالية على الرسيفر (بث مباشر)");
                        channelIds.add("00000004800008");
                    }
                    adapter.notifyDataSetChanged();
                    connectBtn.setEnabled(true);
                });

            } catch (Exception e) {
                isConnected = false;
                runOnUiThread(() -> {
                    statusBar.setText("❌ خطأ في الاتصال: " + e.getMessage());
                    connectBtn.setEnabled(true);
                });
            }
        }).start();
    }

    private void parseChannelsFromJson(String jsonText) {
        try {
            int start = jsonText.indexOf("{");
            int end = jsonText.lastIndexOf("}");
            if (start == -1 || end == -1) return;
            JSONObject root = new JSONObject(jsonText.substring(start, end + 1));
            JSONArray arr = root.optJSONArray("array");
            if (arr == null) arr = root.optJSONArray("ProgramList");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject ch = arr.getJSONObject(i);
                    String name = ch.optString("ProgramName", ch.optString("ServiceName", ""));
                    String id = ch.optString("ProgramId", ch.optString("ServiceID", ""));
                    if (!name.isEmpty() && !id.isEmpty()) {
                        channelNames.add((i + 1) + ". " + name);
                        channelIds.add(id);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void switchAndPlayChannel(String ip, String programId, String reqCode) {
        statusBar.setText("⏳ جاري تحضير البث للقناة (" + programId + ")...");
        new Thread(() -> {
            try {
                if (!isConnected || controlSocket == null || controlSocket.isClosed()) {
                    controlSocket = new Socket();
                    controlSocket.connect(new InetSocketAddress(ip, 20000), 2500);
                    controlOut = controlSocket.getOutputStream();
                    controlIn = controlSocket.getInputStream();
                    isConnected = true;
                }
                String cmd = "{\"array\":[{\"ProgramId\":\"" + programId + "\",\"TvState\":\"0\"}],\"request\":\"" + reqCode + "\"}";
                sendPacket(cmd);
                Thread.sleep(400);

                String streamUrl = "http://" + ip + ":8085/player.3145737";
                runOnUiThread(() -> {
                    statusBar.setText("📡 البث المباشر يعمل: " + streamUrl);
                    Media media = new Media(libVLC, Uri.parse(streamUrl));
                    media.addOption(":network-caching=300");
                    mediaPlayer.setMedia(media);
                    media.release();
                    mediaPlayer.play();
                });
            } catch (Exception e) {
                runOnUiThread(() -> statusBar.setText("❌ تعذر بدء البث: " + e.getMessage()));
            }
        }).start();
    }

    private void startHeartbeatThread() {
        new Thread(() -> {
            while (isConnected && controlSocket != null && !controlSocket.isClosed()) {
                try {
                    Thread.sleep(5000);
                    sendPacket("{\"request\":\"26\"}");
                } catch (Exception e) {
                    isConnected = false;
                    break;
                }
            }
        }).start();
    }

    private byte[] readStream(InputStream in, int ms) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        long end = System.currentTimeMillis() + ms;
        byte[] buf = new byte[4096];
        while (System.currentTimeMillis() < end) {
            if (in.available() > 0) {
                int read = in.read(buf);
                if (read > 0) out.write(buf, 0, read);
            } else {
                Thread.sleep(40);
            }
        }
        return out.toByteArray();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isConnected = false;
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            mediaPlayer.detachViews();
            mediaPlayer.release();
        }
        if (libVLC != null) libVLC.release();
        try {
            if (controlSocket != null) controlSocket.close();
        } catch (Exception ignored) {
        }
    }
}
