package com.geant.tv;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Environment;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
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
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.Inflater;

public class MainActivity extends AppCompatActivity {

    static class ChannelItem {
        String id;
        String name;
        String sat;

        ChannelItem(String id, String name, String sat) {
            this.id = id;
            this.name = name;
            this.sat = sat;
        }
    }

    private EditText ipInput, searchInput;
    private Button connectBtn, recBtn, playerModeBtn, sleepBtn, fullScreenBtn;
    private TextView statusBar, timerBadge;
    private FrameLayout videoContainer;
    private LinearLayout controlsWrapper, satBar;
    private VLCVideoLayout videoLayout;
    private LibVLC libVLC;
    private MediaPlayer mediaPlayer;

    private ArrayAdapter<String> adapter;
    private final List<ChannelItem> allChannels = new ArrayList<>();
    private final List<ChannelItem> displayedChannels = new ArrayList<>();
    private final List<String> displayedTitles = new ArrayList<>();
    private final List<ChannelItem> recentChannels = new ArrayList<>();
    private final Set<String> availableSats = new LinkedHashSet<>();
    private final Map<String, String> satIndexToName = new LinkedHashMap<>();

    private String selectedSat = "ALL";
    private boolean showingRecents = false;
    private int currentChannelIndex = 0;
    private int playerMode = 0; // 0: تلقائي متوازن, 1: برمجي, 2: خارجي (VLC/MX)

    private Socket controlSocket;
    private OutputStream controlOut;
    private InputStream controlIn;
    private volatile boolean isConnected = false;
    private volatile boolean isRecording = false;
    private CountDownTimer sleepTimer;
    private boolean isFullScreen = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        initVlcEngine();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#090D16"));
        root.setPadding(20, 28, 20, 16);

        // 1. الشريط العلوي
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(0, 0, 0, 10);

        TextView title = new TextView(this);
        title.setText("📺 GeantTV Pro");
        title.setTextColor(Color.parseColor("#10B981"));
        title.setTextSize(18);
        title.setTypeface(null, Typeface.BOLD);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(title);

        timerBadge = new TextView(this);
        timerBadge.setTextColor(Color.parseColor("#34D399"));
        timerBadge.setTextSize(12);
        timerBadge.setPadding(0, 0, 12, 0);
        topBar.addView(timerBadge);

        playerModeBtn = createChipButton("⚡ مشغل: متوازن", "#064E3B", "#10B981");
        sleepBtn = createChipButton("⏲ نوم", "#1E293B", "#E2E8F0");
        topBar.addView(playerModeBtn);
        topBar.addView(sleepBtn);
        root.addView(topBar);

        // 2. شاشة الفيديو
        videoContainer = new FrameLayout(this);
        videoContainer.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams vParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.36f);
        vParams.bottomMargin = 10;
        videoContainer.setLayoutParams(vParams);

        videoLayout = new VLCVideoLayout(this);
        videoLayout.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        videoContainer.addView(videoLayout);

        fullScreenBtn = createChipButton("⛶ تكبير", "#80000000", "#10B981");
        FrameLayout.LayoutParams fsParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        fsParams.gravity = Gravity.BOTTOM | Gravity.END;
        fsParams.setMargins(12, 12, 12, 12);
        fullScreenBtn.setLayoutParams(fsParams);
        videoContainer.addView(fullScreenBtn);

        root.addView(videoContainer);
        mediaPlayer.attachViews(videoLayout, null, false, false);

        // 3. حاوية التحكم والقنوات
        controlsWrapper = new LinearLayout(this);
        controlsWrapper.setOrientation(LinearLayout.VERTICAL);
        controlsWrapper.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.64f));

        LinearLayout remoteRow = new LinearLayout(this);
        remoteRow.setOrientation(LinearLayout.HORIZONTAL);
        remoteRow.setGravity(Gravity.CENTER);

        Button prevBtn = createActionBtn("⏮", "#1E293B", Color.WHITE);
        Button volDownBtn = createActionBtn("🔉 -", "#1E293B", Color.WHITE);
        Button playTvBtn = createActionBtn("▶ تشغيل البث", "#10B981", Color.BLACK);
        Button volUpBtn = createActionBtn("🔊 +", "#1E293B", Color.WHITE);
        recBtn = createActionBtn("⏺ تسجيل", "#7F1D1D", Color.WHITE);
        Button nextBtn = createActionBtn("⏭", "#1E293B", Color.WHITE);

        remoteRow.addView(prevBtn);
        remoteRow.addView(volDownBtn);
        remoteRow.addView(playTvBtn);
        remoteRow.addView(volUpBtn);
        remoteRow.addView(recBtn);
        remoteRow.addView(nextBtn);
        controlsWrapper.addView(remoteRow);

        LinearLayout connRow = new LinearLayout(this);
        connRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cParams.topMargin = 10;
        connRow.setLayoutParams(cParams);

        SharedPreferences prefs = getSharedPreferences("GeantPrefs", MODE_PRIVATE);
        ipInput = new EditText(this);
        ipInput.setText(prefs.getString("last_ip", "10.18.114.145"));
        ipInput.setTextColor(Color.WHITE);
        ipInput.setBackground(makeRoundedBg("#111827", "#1F2937", 14));
        ipInput.setPadding(20, 14, 20, 14);
        ipInput.setInputType(InputType.TYPE_CLASS_PHONE);
        LinearLayout.LayoutParams ipP = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ipP.rightMargin = 10;
        ipInput.setLayoutParams(ipP);
        connRow.addView(ipInput);

        connectBtn = new Button(this);
        connectBtn.setText("اتصال وجلب القنوات");
        connectBtn.setTextColor(Color.BLACK);
        connectBtn.setTypeface(null, Typeface.BOLD);
        connectBtn.setBackground(makeRoundedBg("#10B981", "#34D399", 14));
        connectBtn.setPadding(22, 14, 22, 14);
        connRow.addView(connectBtn);
        controlsWrapper.addView(connRow);

        statusBar = new TextView(this);
        statusBar.setText("جاهز للربط مع رسيفر Geant / Starsat");
        statusBar.setTextColor(Color.parseColor("#94A3B8"));
        statusBar.setTextSize(12);
        statusBar.setPadding(4, 8, 4, 8);
        controlsWrapper.addView(statusBar);

        HorizontalScrollView satScroll = new HorizontalScrollView(this);
        satScroll.setHorizontalScrollBarEnabled(false);
        satBar = new LinearLayout(this);
        satBar.setOrientation(LinearLayout.HORIZONTAL);
        satScroll.addView(satBar);
        controlsWrapper.addView(satScroll);

        searchInput = new EditText(this);
        searchInput.setHint("🔍 ابحث عن قناة...");
        searchInput.setHintTextColor(Color.parseColor("#64748B"));
        searchInput.setTextColor(Color.WHITE);
        searchInput.setBackground(makeRoundedBg("#111827", "#1E293B", 12));
        searchInput.setPadding(18, 12, 18, 12);
        LinearLayout.LayoutParams sParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sParams.topMargin = 8;
        sParams.bottomMargin = 8;
        searchInput.setLayoutParams(sParams);
        controlsWrapper.addView(searchInput);

        ListView channelListView = new ListView(this);
                channelListView.setBackgroundColor(Color.parseColor("#0F172A"));
        channelListView.setDividerHeight(1);
        channelListView.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, displayedTitles);
        channelListView.setAdapter(adapter);
        controlsWrapper.addView(channelListView);

        root.addView(controlsWrapper);
        setContentView(root);
        rebuildSatBar();
        
        connectBtn.setOnClickListener(v -> {
            String ip = ipInput.getText().toString().trim();
            if (!ip.isEmpty()) {
                prefs.edit().putString("last_ip", ip).apply();
                connectAndFetchChannels(ip);
            }
        });

        playTvBtn.setOnClickListener(v -> {
            if (!displayedChannels.isEmpty()) {
                selectAndPlayChannel(displayedChannels.get(currentChannelIndex), "1000");
            } else {
                String ip = ipInput.getText().toString().trim();
                if (!ip.isEmpty()) startStreamWithSelectedPlayer(ip);
            }
        });

        volUpBtn.setOnClickListener(v -> adjustVolume(AudioManager.ADJUST_RAISE));
        volDownBtn.setOnClickListener(v -> adjustVolume(AudioManager.ADJUST_LOWER));
        recBtn.setOnClickListener(v -> toggleRecording(ipInput.getText().toString().trim()));

        playerModeBtn.setOnClickListener(v -> {
            playerMode = (playerMode + 1) % 3;
            if (playerMode == 0) playerModeBtn.setText("⚡ مشغل: متوازن");
            else if (playerMode == 1) playerModeBtn.setText("🎬 مشغل: برمجي");
            else playerModeBtn.setText("📱 مشغل: خارجي");
            Toast.makeText(this, "تم تبديل المشغل", Toast.LENGTH_SHORT).show();
        });

        sleepBtn.setOnClickListener(v -> showSleepTimerDialog());
        fullScreenBtn.setOnClickListener(v -> toggleFullScreen());

        prevBtn.setOnClickListener(v -> {
            if (!displayedChannels.isEmpty()) {
                currentChannelIndex = (currentChannelIndex - 1 + displayedChannels.size()) % displayedChannels.size();
                selectAndPlayChannel(displayedChannels.get(currentChannelIndex), "1009");
            }
        });

        nextBtn.setOnClickListener(v -> {
            if (!displayedChannels.isEmpty()) {
                currentChannelIndex = (currentChannelIndex + 1) % displayedChannels.size();
                selectAndPlayChannel(displayedChannels.get(currentChannelIndex), "1009");
            }
        });

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { applyFilter(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        channelListView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < displayedChannels.size()) {
                currentChannelIndex = position;
                selectAndPlayChannel(displayedChannels.get(position), "1009");
            }
        });
    }

    private void initVlcEngine() {
        ArrayList<String> options = new ArrayList<>();
        options.add("--network-caching=1800");
        options.add("--live-caching=1800");
        options.add("--drop-late-frames");
        options.add("--skip-frames");
        options.add("--http-reconnect");
        options.add("--http-user-agent=AppleCoreMedia/1.0.0.9A405");
        libVLC = new LibVLC(this, options);
        mediaPlayer = new MediaPlayer(libVLC);
    }

    private void adjustVolume(int direction) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am != null) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
    }

    private void toggleFullScreen() {
        isFullScreen = !isFullScreen;
        if (isFullScreen) {
            controlsWrapper.setVisibility(View.GONE);
            videoContainer.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            fullScreenBtn.setText("🗗 تصغير");
        } else {
            controlsWrapper.setVisibility(View.VISIBLE);
            LinearLayout.LayoutParams vParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.36f);
            vParams.bottomMargin = 10;
            videoContainer.setLayoutParams(vParams);
            fullScreenBtn.setText("⛶ تكبير");
        }
    }

    private void showSleepTimerDialog() {
        String[] items = {"إلغاء المؤقت", "15 دقيقة", "30 دقيقة", "45 دقيقة", "60 دقيقة"};
        int[] mins = {0, 15, 30, 45, 60};
        new AlertDialog.Builder(this)
                .setTitle("⏲ ضبط مؤقت النوم")
                .setItems(items, (dialog, which) -> {
                    if (sleepTimer != null) sleepTimer.cancel();
                    if (mins[which] == 0) {
                        timerBadge.setText("");
                    } else {
                        sleepTimer = new CountDownTimer(mins[which] * 60 * 1000L, 1000) {
                            @Override
                            public void onTick(long left) {
                                timerBadge.setText("⏲ " + (left / 60000) + ":" + String.format(Locale.US, "%02d", (left / 1000) % 60));
                            }
                            @Override
                            public void onFinish() {
                                timerBadge.setText("");
                                if (mediaPlayer != null) mediaPlayer.stop();
                                isRecording = false;
                                finish();
                            }
                        }.start();
                    }
                }).show();
    }

    private void toggleRecording(String ip) {
        if (isRecording) {
            isRecording = false;
            recBtn.setText("⏺ تسجيل");
            recBtn.setBackground(makeRoundedBg("#7F1D1D", "#991B1B", 10));
            Toast.makeText(this, "✅ تم الحفظ في Download/GeantTV_Records", Toast.LENGTH_LONG).show();
            return;
        }
        isRecording = true;
        recBtn.setText("⏹ إيقاف");
        recBtn.setBackground(makeRoundedBg("#DC2626", "#EF4444", 10));
        new Thread(() -> {
            try {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "GeantTV_Records");
                if (!dir.exists()) dir.mkdirs();
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                File outFile = new File(dir, "GeantTV_" + stamp + ".ts");
                HttpURLConnection conn = (HttpURLConnection) new URL("http://" + ip + ":8085/player.3145737").openConnection();
                conn.setRequestProperty("User-Agent", "AppleCoreMedia/1.0.0.9A405");
                InputStream in = conn.getInputStream();
                FileOutputStream fos = new FileOutputStream(outFile);
                byte[] buf = new byte[4096];
                int len;
                while (isRecording && (len = in.read(buf)) != -1) fos.write(buf, 0, len);
                fos.close();
                in.close();
                conn.disconnect();
            } catch (Exception e) {
                isRecording = false;
                runOnUiThread(() -> recBtn.setText("⏺ تسجيل"));
            }
        }).start();
    }

    private void rebuildSatBar() {
        satBar.removeAllViews();
        Button allBtn = createChipButton("📡 الكل (" + allChannels.size() + ")",
                !showingRecents && "ALL".equals(selectedSat) ? "#10B981" : "#1E293B",
                !showingRecents && "ALL".equals(selectedSat) ? "#000000" : "#E2E8F0");
        allBtn.setOnClickListener(v -> { showingRecents = false; selectedSat = "ALL"; rebuildSatBar(); applyFilter(); });
        satBar.addView(allBtn);

        Button recentsBtn = createChipButton("🕒 الأخيرة (" + recentChannels.size() + ")",
                showingRecents ? "#10B981" : "#1E293B",
                showingRecents ? "#000000" : "#E2E8F0");
        recentsBtn.setOnClickListener(v -> { showingRecents = true; rebuildSatBar(); applyFilter(); });
        satBar.addView(recentsBtn);

        for (String sat : availableSats) {
            boolean active = !showingRecents && sat.equals(selectedSat);
            Button sBtn = createChipButton("🛰️ " + sat, active ? "#10B981" : "#1E293B", active ? "#000000" : "#E2E8F0");
            sBtn.setOnClickListener(v -> { showingRecents = false; selectedSat = sat; rebuildSatBar(); applyFilter(); });
            satBar.addView(sBtn);
        }
    }

    private void applyFilter() {
        displayedChannels.clear();
        displayedTitles.clear();
        String query = searchInput.getText().toString().trim().toLowerCase();
        List<ChannelItem> source = showingRecents ? recentChannels : allChannels;
        for (ChannelItem ch : source) {
            boolean satOk = showingRecents || "ALL".equals(selectedSat) || ch.sat.equalsIgnoreCase(selectedSat);
            boolean qOk = query.isEmpty() || ch.name.toLowerCase().contains(query);
            if (satOk && qOk) {
                displayedChannels.add(ch);
                displayedTitles.add(displayedChannels.size() + ". " + ch.name + "  [" + ch.sat + "]");
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void selectAndPlayChannel(ChannelItem ch, String reqCode) {
        String ip = ipInput.getText().toString().trim();
        recentChannels.remove(ch);
        recentChannels.add(0, ch);
        if (recentChannels.size() > 15) recentChannels.remove(recentChannels.size() - 1);

        statusBar.setText("⏳ جاري تحضير القناة: " + ch.name);
        new Thread(() -> {
            try {
                if (!isConnected || controlSocket == null || controlSocket.isClosed()) {
                    controlSocket = new Socket();
                    controlSocket.connect(new InetSocketAddress(ip, 20000), 2500);
                    controlOut = controlSocket.getOutputStream();
                    controlIn = controlSocket.getInputStream();
                    isConnected = true;
                }
                String cmd = "{\"array\":[{\"ProgramId\":\"" + ch.id + "\",\"TvState\":\"0\"}],\"request\":\"" + reqCode + "\"}";
            
