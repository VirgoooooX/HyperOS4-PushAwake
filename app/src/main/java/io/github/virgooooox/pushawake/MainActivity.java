package io.github.virgooooox.pushawake;

import android.app.Activity;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/** Modern native management UI. All scans and log reads run off the UI thread. */
public final class MainActivity extends Activity {
    private UiKit ui;
    private AboutPage about;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService policyWorker = Executors.newSingleThreadExecutor();
    private long policyGeneration, writeSequence;
    private boolean connecting;
    private final ArrayList<App> apps = new ArrayList<>();
    private final Set<String> wake = new HashSet<>(), now = new HashSet<>();
    private SharedPreferences prefs;
    private NightFreezePolicy night = NightFreezePolicy.NATIVE;
    private boolean nightSaving;
    private boolean mcsCloudEnabled;
    private boolean mcsCloudSaving;
    private boolean mcsMappingGood;
    private String mcsMappingSource="unchecked", mcsMappingDetail="";
    private boolean mcsMappingRetry;
    private XposedService service;
    private boolean ready, selectedOnly, scanning, cacheReady, preferDynamic;
    private boolean destroyed;
    private XposedServiceHelper.OnServiceListener serviceListener;
    private int tab = 0;
    private String query = "", versionKey = "";
    private String scanTitle = "待检查", scanDetail = "连接 LSPosed 后检查当前 GMS 版本", connectionText = "等待 LSPosed 连接";
    private String gmsLabel = "—", gmsCode = "—", mappingSource = "未确认";
    private boolean scanGood, refreshing;
    private RuntimeStatus runtime;
    private String statusNote = "", observedAt = "";

    private LinearLayout root, content, overviewPage, applicationsPage;
    private ScrollView scroll;
    private ListView appList;
    private AppAdapter adapter;
    private TextView segAll, segSelected, dashboardWakeCount, dashboardNowCount, emptyView;
    private LinearLayout policyBanner;
    private FrameLayout addButton, clearSearchBtn;
    private final FrameLayout[] navPills = new FrameLayout[3];
    private final UiKit.GlyphView[] navIcons = new UiKit.GlyphView[3];
    private final TextView[] navLabels = new TextView[3];
    private final ArrayList<App> visibleApps = new ArrayList<>();

    private static final int SWITCH_COLUMN_DP = 60;

    private record App(String label, String pkg, Drawable icon) {}

    private String ownVersion() { return BuildConfig.VERSION_NAME; }
    private int ownCode() { return BuildConfig.VERSION_CODE; }

    private final BroadcastReceiver updateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i.getData() != null && "com.google.android.gms".equals(i.getData().getSchemeSpecificPart())) {
                versionKey = "";
                cacheReady = false;
                scanGood = false;
                mappingSource="未确认";
                mcsMappingGood=false;mcsMappingSource="unchecked";mcsMappingDetail="";mcsMappingRetry=false;
                scanTitle = "GMS 已更新";
                scanDetail = "正在重新检查安装身份";
                AdaptationJobs.scheduleOnce(c);
                checkVersion();
            }
        }
    };

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new UiKit(this);
        ui.applySystemBars();

        if (b != null) {
            tab = Math.max(0, Math.min(2, b.getInt("tab")));
            query = b.getString("query", "");
            selectedOnly = b.getBoolean("selected");
        }

        root = ui.column();
        root.setBackgroundColor(ui.bg);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            Insets keyboard = insets.getInsets(WindowInsets.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard.bottom));
            return insets;
        });

        FrameLayout pages = new FrameLayout(this);
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));

        buildOverviewPage(pages);
        buildApplicationsPage(pages);
        about = new AboutPage(this,ui,pages);
        if(getIntent().getBooleanExtra("about",false))tab=2;
        buildBottomNav();

        setContentView(root);
        render(false);
        showTab();

        IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(updateReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(updateReceiver, f);
        }

        worker.execute(() -> {
            List<App> found = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            try {
                Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                PackageManager pm = getPackageManager();
                for (ResolveInfo ri : pm.queryIntentActivities(launcher, 0)) {
                    String pkg = ri.activityInfo.packageName;
                    if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                    found.add(new App(ri.loadLabel(pm).toString(), pkg, ri.loadIcon(pm)));
                }
                found.sort(Comparator.comparing(App::label, String.CASE_INSENSITIVE_ORDER));
            } catch (Throwable ignored) {}
            onUi(() -> {
                apps.clear();
                apps.addAll(found);
                renderApps();
            });
        });

        serviceListener = new XposedServiceHelper.OnServiceListener() {
            @Override public void onServiceBind(XposedService s) { onUi(() -> connect(s)); }
            @Override public void onServiceDied(XposedService s) {
                onUi(() -> {
                    if (service == s) {
                        policyGeneration++;
                        connecting = false;
                        service = null;
                        prefs = null;
                        ready = false;
                        connectionText = "LSPosed 服务已断开";
                        versionKey = "";
                        scanGood=false;cacheReady=false;mappingSource="未确认";scanTitle="待检查";scanDetail="连接 LSPosed 后检查当前 GMS 版本";
                        mcsMappingGood=false;mcsMappingSource="unchecked";mcsMappingDetail="";mcsMappingRetry=false;
                        render(true);
                    }
                });
            }
        };
        ServiceBroker.add(serviceListener);
        AdaptationJobs.schedulePeriodic(this);
        about.startup();
    }

    private void buildOverviewPage(FrameLayout pages) {
        overviewPage = ui.column();
        pages.addView(overviewPage, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout header = ui.row();
        header.setPadding(ui.dp(20), ui.dp(14), ui.dp(20), ui.dp(10));
        overviewPage.addView(header);

        TextView heading = ui.boldText("PushAwake", 23, ui.ink);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));

        TextView verPill = ui.text("v" + ownVersion(), 11.5f, ui.muted, true);
        verPill.setBackground(ui.rounded(ui.surfaceSubtle, 99, ui.border));
        verPill.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
        header.addView(verPill);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        overviewPage.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        content = ui.column();
        content.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(16));
        scroll.addView(content);
    }

    private void buildBottomNav() {
        View topBorder = new View(this);
        topBorder.setBackgroundColor(ui.border);
        root.addView(topBorder, new LinearLayout.LayoutParams(-1, ui.dp(1)));

        LinearLayout nav = ui.row();
        nav.setBackgroundColor(ui.surface);
        nav.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(6));
        root.addView(nav, new LinearLayout.LayoutParams(-1, -2));

        String[] labels = {"总览", "应用", "关于"};
        int[] glyphs = {UiKit.GlyphView.OVERVIEW, UiKit.GlyphView.APPS, UiKit.GlyphView.HELP};
        for (int i = 0; i < 3; i++) {
            final int index = i;
            LinearLayout item = ui.column();
            item.setGravity(Gravity.CENTER);
            item.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
            item.setContentDescription(labels[i]);
            item.setOnClickListener(v -> selectTab(index));

            FrameLayout pill = new FrameLayout(this);
            UiKit.GlyphView icon = new UiKit.GlyphView(this, glyphs[i], ui.muted);
            pill.addView(icon, new FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER));
            item.addView(pill, new LinearLayout.LayoutParams(ui.dp(56), ui.dp(30)));
            ui.space(item, 4);

            TextView label = ui.text(labels[i], 11.5f, ui.muted, true);
            label.setGravity(Gravity.CENTER);
            item.addView(label, new LinearLayout.LayoutParams(-2, -2));

            navPills[i] = pill;
            navIcons[i] = icon;
            navLabels[i] = label;
            nav.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    @Override protected void onResume() { super.onResume(); if (ready) checkVersion(); }
    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("tab", tab);
        b.putString("query", query);
        b.putBoolean("selected", selectedOnly);
    }
    @Override protected void onDestroy() {
        destroyed = true;
        if (serviceListener != null) ServiceBroker.remove(serviceListener);
        try { unregisterReceiver(updateReceiver); } catch (Exception ignored) {}
        if(about!=null)about.close();
        worker.shutdownNow();
        policyWorker.shutdown();
        super.onDestroy();
    }

    private void onUi(Runnable r) { runOnUiThread(() -> { if (!destroyed) r.run(); }); }

    private void connect(XposedService s) {
        if (service == s && (ready || connecting)) return;
        service = s;
        connecting = true;
        ready = false;
        long generation = ++policyGeneration;
        policyWorker.execute(() -> {
            SharedPreferences remote = null;
            Set<String> w = Set.of(), n = Set.of();
            boolean ok = false;
            String status;
            NightFreezePolicy nf = NightFreezePolicy.NATIVE;
            boolean cloudEnabled = false;
            try {
                remote = s.getRemotePreferences(Policy.PREFS);
                w = new HashSet<>(remote.getStringSet(Policy.WAKE, Set.of(Policy.DEFAULT)));
                n = new HashSet<>(remote.getStringSet(Policy.NOW, Set.of(Policy.DEFAULT)));
                n.retainAll(w);
                try { cloudEnabled = remote.getBoolean(McsPolicy.ENABLED,false); } catch (Throwable ignored) {}
                try { nf = NightFreezePolicy.parse(remote.getString(NightFreezePolicy.KEY, "system")); } catch (Throwable ignored) {}
                ok = true;
                var scope = s.getScope();
                boolean full = (scope.contains("system") || scope.contains("android"))
                    && scope.contains("com.miui.powerkeeper")
                    && scope.contains("com.google.android.gms");
                status = full ? "作用域已完整启用" : "部分核心作用域未勾选";
            } catch (Throwable t) {
                ok = false;
                status = "LSPosed 不可用 · " + t.getClass().getSimpleName();
            }
            SharedPreferences rp = remote;
            Set<String> savedWake = w, savedNow = n;
            boolean valid = ok;
            String msg = status;
            NightFreezePolicy savedNight = nf;
            boolean savedCloudEnabled = cloudEnabled;
            onUi(() -> {
                if (generation != policyGeneration || service != s) return;
                connecting = false;
                prefs = rp;
                ready = valid;
                wake.clear(); wake.addAll(savedWake);
                now.clear(); now.addAll(savedNow);
                night = savedNight;
                mcsCloudEnabled = savedCloudEnabled;
                connectionText = msg;
                render(true);
                if (ready) checkVersion();
            });
        });
    }

    private boolean save() {
        if (!ready || prefs == null) return false;
        now.retainAll(wake);
        Set<String> w = new HashSet<>(wake), n = new HashSet<>(now);
        SharedPreferences remote = prefs;
        XposedService bound = service;
        long generation = policyGeneration, sequence = ++writeSequence;
        policyWorker.execute(() -> {
            boolean success = false;
            try {
                success = remote.edit()
                    .putStringSet(Policy.WAKE, w)
                    .putStringSet(Policy.NOW, n)
                    .putBoolean(Policy.MONITOR, false)
                    .commit();
            } catch (Throwable ignored) {}
            boolean ok = success;
            onUi(() -> {
                if (generation != policyGeneration || sequence != writeSequence || service != bound) return;
                if (!ok) {
                    Toast.makeText(this, "保存失败，重新读取配置", Toast.LENGTH_LONG).show();
                    ready = false;
                    connect(bound);
                }
            });
        });
        return true;
    }

    private void checkVersion() {
        if (!ready || scanning) return;
        try {
            var p = getPackageManager().getPackageInfo("com.google.android.gms", 0);
            gmsLabel = p.versionName;
            gmsCode = Long.toString(p.getLongVersionCode());
            String k = gmsCode + ":" + p.lastUpdateTime;
            if (!k.equals(versionKey)) {
                versionKey = k;
                scanGood=false;cacheReady=false;mappingSource="未确认";
                mcsMappingGood=false;mcsMappingSource="unchecked";mcsMappingDetail="";mcsMappingRetry=false;
                scanGms(false);
            }
        } catch (Exception e) {
            scanTitle = "GMS 不可用";
            scanDetail = "未检测到 Google Play 服务";
            scanGood = false;cacheReady=false;mappingSource="未确认";versionKey="";gmsLabel="—";gmsCode="—";
            mcsMappingGood=false;mcsMappingSource="unchecked";mcsMappingDetail="";mcsMappingRetry=false;
            render(true);
        }
    }

    private void scanGms(boolean manual) {
        if (scanning || !ready || service == null) return;
        scanning = true;
        scanTitle = manual ? "扫描中" : "正在检查";
        scanDetail = "后台校验 APK 指纹与 DEX 结构";
        render(true);
        XposedService bound = service;
        worker.execute(() -> {
            var result = AdaptationEngine.check(getApplicationContext(), bound, manual);
            AdaptationNotice.update(getApplicationContext(), result);
            onUi(() -> {
                scanning = false;
                if (service != bound) {
                    versionKey = "";
                    if (ready) checkVersion();
                    return;
                }
                if(versionKey.isEmpty()){
                    mcsMappingGood=false;mcsMappingSource="unchecked";
                    if(ready)checkVersion();return;
                }
                scanTitle = result.title();
                mcsMappingGood = result.mcsGood();
                mcsMappingSource = result.mcsSource();
                mcsMappingDetail = result.mcsDetail();
                mcsMappingRetry = result.mcsRetry();
                scanDetail = result.detail();
                mappingSource = result.source();
                cacheReady = result.cached();
                scanGood = result.good();
                preferDynamic = result.test();
                if (tab == 0) render(true);
                if (versionKey.isEmpty() && ready) checkVersion();
            });
        });
    }

    private void toggleDynamic() {
        if (!BuildConfig.DEBUG || !cacheReady || service == null || scanning) return;
        try {
            var c = service.getRemotePreferences(MappingStore.PREFS);
            if (!c.edit().putBoolean(MappingStore.TEST_DYNAMIC, !preferDynamic).commit()) {
                throw new IllegalStateException("commit");
            }
            preferDynamic = !preferDynamic;
            mappingSource = preferDynamic ? "动态缓存（测试）" : "静态优先";
            scanDetail = "测试来源已修改。等待 GMS 重新加载，当前进程不会立即切换。";
            render(true);
        } catch (Throwable t) {
            Toast.makeText(this, "写入失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshStatus() {
        if (refreshing) return;
        refreshing = true;
        statusNote = "";
        render(true);
        worker.execute(() -> {
            RuntimeStatus data = null;
            String note = "";
            try {
                data = RuntimeStatusReader.read(ownCode());
            } catch (Throwable t) {
                note = "未取得 Root 状态读取权限，推送修复与版本适配不受影响。";
            }
            RuntimeStatus result = data;
            String msg = note;
            onUi(() -> {
                refreshing = false;
                runtime = result;
                statusNote = msg;
                observedAt = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
                render(true);
            });
        });
    }

    private void selectTab(int n) {
        if (tab == n) return;
        tab = n;
        showTab();
    }

    private void showTab() {
        overviewPage.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        applicationsPage.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
        about.show(tab==2);
        if (tab != 1) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
        for (int i = 0; i < 3; i++) {
            boolean active = (i == tab);
            navPills[i].setBackground(active ? ui.rounded(ui.accentBg, 99, 0) : null);
            navIcons[i].setColor(active ? ui.accent : ui.muted);
            navLabels[i].setTextColor(active ? ui.accent : ui.muted);
        }
    }

    private void render(boolean preserve) {
        if (destroyed || root == null) return;
        int y = scroll.getScrollY();
        content.removeAllViews();
        buildDashboard();
        if (preserve) scroll.post(() -> scroll.scrollTo(0, y));
        renderApps();
    }

    // ==================== Overview Page ====================

    private void buildDashboard() {
        buildHeroCard();
        buildRuntimeCard();
        buildNightFreezeCard();
        buildMcsCloudCard();
        buildAdaptationCard();
    }

    private void buildHeroCard() {
        boolean fullScope = ready && connectionText.contains("完整");
        LinearLayout card = ui.column();
        card.setBackground(ui.rounded(ui.heroBg, 20, ui.heroBorder));
        card.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(14));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.bottomMargin = ui.dp(12);
        content.addView(card, clp);

        LinearLayout top = ui.row();
        card.addView(top);

        FrameLayout emblem = ui.iconBadge(
            UiKit.GlyphView.BOLT,
            fullScope ? ui.accent : ui.amber,
            fullScope ? ui.accentBg : ui.amberBg,
            42, 22
        );
        top.addView(emblem);
        ui.gap(top, 12);

        LinearLayout titles = ui.column();
        String titleStr = fullScope ? "LSPosed 已就绪" : ready ? "请检查模块作用域" : "等待 LSPosed 连接";
        titles.addView(ui.text(titleStr, 16.5f, ui.ink, true));
        ui.space(titles, 3);
        titles.addView(ui.text(connectionText, 12, ui.muted, false));
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        ui.gap(top, 8);

        String badgeText = fullScope ? "已激活" : ready ? "待检查" : "未连接";
        int badgeFg = fullScope ? ui.green : ui.amber;
        int badgeBg = fullScope ? ui.greenBg : ui.amberBg;
        top.addView(ui.statusBadge(badgeText, badgeFg, badgeBg, true));

        ui.space(card, 14);

        LinearLayout stats = ui.row();
        card.addView(stats);

        LinearLayout wakeTile = statTile("FCM 唤醒", Integer.toString(wake.size()), ui.ink);
        dashboardWakeCount = (TextView) wakeTile.getTag();
        stats.addView(wakeTile, new LinearLayout.LayoutParams(0, -2, 1));
        ui.gap(stats, 10);

        LinearLayout nowTile = statTile("即时投递", Integer.toString(now.size()), ui.accent);
        dashboardNowCount = (TextView) nowTile.getTag();
        stats.addView(nowTile, new LinearLayout.LayoutParams(0, -2, 1));

        ui.space(card, 10);

        LinearLayout manageRow = ui.row();
        manageRow.setBackground(ui.ripple(Color.TRANSPARENT, 12, 0));
        manageRow.setPadding(ui.dp(6), ui.dp(8), ui.dp(4), ui.dp(4));
        manageRow.setOnClickListener(v -> selectTab(1));
        manageRow.addView(ui.text("管理应用推送策略", 13, ui.accent, true), new LinearLayout.LayoutParams(0, -2, 1));
        UiKit.GlyphView arrow = new UiKit.GlyphView(this, UiKit.GlyphView.CHEVRON, ui.accent);
        manageRow.addView(arrow, new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16)));
        card.addView(manageRow);
    }

    private LinearLayout statTile(String label, String value, int valueColor) {
        LinearLayout tile = ui.column();
        tile.setBackground(ui.ripple(ui.surfaceSubtle, 14, 0));
        tile.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        tile.setOnClickListener(v -> selectTab(1));

        tile.addView(ui.text(label, 12, ui.muted, true));
        ui.space(tile, 6);

        LinearLayout numRow = ui.row();
        TextView num = ui.boldText(value, 22, valueColor);
        numRow.addView(num);
        ui.gap(numRow, 5);
        TextView unit = ui.text("个应用", 11.5f, ui.muted, false);
        unit.setPadding(0, ui.dp(4), 0, 0);
        numRow.addView(unit);
        tile.addView(numRow);
        tile.setTag(num);
        return tile;
    }

    private void buildRuntimeCard() {
        LinearLayout card = ui.card(content);

        LinearLayout head = ui.row();
        card.addView(head);

        LinearLayout titleCol = ui.column();
        titleCol.addView(ui.text("运行状态", 16, ui.ink, true));
        ui.space(titleCol, 2);
        String sub = runtime != null ? "检测于 " + observedAt + " · 状态快照"
            : (!statusNote.isEmpty() ? "未获取 Root 权限" : "可选检测，需 Root 权限");
        titleCol.addView(ui.text(sub, 12, ui.muted, false));
        head.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1));
        ui.gap(head, 8);

        TextView checkBtn = ui.tonalButton(refreshing ? "检测中…" : "检测", this::refreshStatus);
        checkBtn.setEnabled(!refreshing);
        checkBtn.setAlpha(refreshing ? 0.55f : 1f);
        checkBtn.setMinHeight(ui.dp(36));
        checkBtn.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
        head.addView(checkBtn);

        ui.space(card, 12);

        LinearLayout listBox = ui.column();
        listBox.setBackground(ui.rounded(ui.surfaceSubtle, 14, 0));
        listBox.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(4));
        card.addView(listBox);

        addLayerRow(listBox, "GMS 连接保护", RuntimeStatus.NETWORK, true);
        addLayerRow(listBox, "HyperOS 唤醒修复", RuntimeStatus.WAKE, true);

        var q = runtime == null ? null : runtime.signals.get("queue");
        String qLabel = q == null ? "未检测"
            : q.state().equals("mounted") ? "已挂载"
            : q.state().equals("unavailable") ? "原生回退" : "有异常";
        int qFg = q == null ? ui.muted : q.state().equals("mounted") ? ui.green : ui.amber;
        int qBg = q == null ? ui.surface : q.state().equals("mounted") ? ui.greenBg : ui.amberBg;
        addStatusRow(listBox, "GMS 即时投递", qLabel, qFg, qBg, true);
        var m = runtime == null ? null : runtime.signals.get("mcs_cloud");
        String mLabel = m == null ? "未检测" : m.state().equals("mounted") ? (mcsCloudEnabled ? "已挂载" : "已挂载，关闭") : m.state().equals("unavailable") ? "原生回退" : "有异常";
        int mFg = m == null ? ui.muted : m.state().equals("mounted") ? ui.green : ui.amber;
        int mBg = m == null ? ui.surface : m.state().equals("mounted") ? ui.greenBg : ui.amberBg;
        addStatusRow(listBox, "MCS 云端即时投递", mLabel, mFg, mBg, true);


        String cLabel = runtime == null ? "未检测"
            : runtime.connection.equals("true") ? "已连接"
            : runtime.connection.equals("false") ? "未连接" : "未确认";
        int cFg = runtime == null ? ui.muted : runtime.connection.equals("true") ? ui.green : ui.amber;
        int cBg = runtime == null ? ui.surface : runtime.connection.equals("true") ? ui.greenBg : ui.amberBg;
        addStatusRow(listBox, "FCM 长连接", cLabel, cFg, cBg, false);

        if (!statusNote.isEmpty()) {
            ui.space(card, 10);
            TextView tip = ui.text(statusNote, 12, ui.amber, false);
            tip.setBackground(ui.rounded(ui.amberBg, 10, 0));
            tip.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
            card.addView(tip, new LinearLayout.LayoutParams(-1, -2));
        }

        if (runtime != null) {
            ui.space(card, 8);
            LinearLayout detailRow = ui.row();
            detailRow.setBackground(ui.ripple(Color.TRANSPARENT, 10, 0));
            detailRow.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(2));
            detailRow.setOnClickListener(v -> showRuntimeDetails());
            detailRow.addView(ui.text("查看全部检测信号", 13, ui.accent, true), new LinearLayout.LayoutParams(0, -2, 1));
            UiKit.GlyphView arrow = new UiKit.GlyphView(this, UiKit.GlyphView.CHEVRON, ui.accent);
            detailRow.addView(arrow, new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16)));
            card.addView(detailRow);
        }
    }

    private void addLayerRow(LinearLayout parent, String label, Set<String> checks, boolean withDivider) {
        if (runtime == null) {
            addStatusRow(parent, label, "未检测", ui.muted, ui.surface, withDivider);
            return;
        }
        int n = runtime.confirmed(checks);
        boolean fail = runtime.failed(checks);
        String text = fail ? "有异常" : n == checks.size() ? "已挂载" : n > 0 ? "部分挂载" : "未确认";
        int fg = fail ? ui.amber : n == checks.size() ? ui.green : ui.muted;
        int bg = fail ? ui.amberBg : n == checks.size() ? ui.greenBg : ui.surface;
        addStatusRow(parent, label, text, fg, bg, withDivider);
    }

    private void addStatusRow(LinearLayout parent, String name, String state, int fg, int bgFill, boolean withDivider) {
        LinearLayout r = ui.row();
        r.setMinimumHeight(ui.dp(40));
        r.addView(ui.text(name, 13.5f, ui.ink, false), new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(ui.statusBadge(state, fg, bgFill, true));
        parent.addView(r);
        if (withDivider) ui.dividerLine(parent, 0);
    }

    private void buildNightFreezeCard() {
        boolean enabled = ready && !nightSaving;
        LinearLayout card = ui.row();
        card.setBackground(ui.ripple(ui.surface, 18, ui.border));
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(14), ui.dp(14));
        card.setEnabled(enabled);
        card.setAlpha(enabled ? 1f : 0.6f);
        card.setOnClickListener(v -> showNightPolicy());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = ui.dp(12);
        content.addView(card, lp);

        card.addView(ui.iconBadge(UiKit.GlyphView.MOON, ui.accent, ui.accentBg, 38, 19));
        ui.gap(card, 12);

        LinearLayout info = ui.column();
        info.addView(ui.text("夜间冻结", 15.5f, ui.ink, true));
        ui.space(info, 2);
        info.addView(ui.text("控制 Night Freeze 新冻结策略", 12, ui.muted, false));
        card.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        ui.gap(card, 8);

        String val = nightSaving ? "保存中…" : nightLabel(night);
        boolean customOrOff = night.mode() != NightFreezePolicy.SYSTEM;
        card.addView(ui.statusBadge(val, customOrOff ? ui.accent : ui.inkSecondary, customOrOff ? ui.accentBg : ui.surfaceSubtle, false));
        ui.gap(card, 4);
        UiKit.GlyphView arrow = new UiKit.GlyphView(this, UiKit.GlyphView.CHEVRON, ui.muted);
        card.addView(arrow, new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16)));
    }

    private void buildMcsCloudCard() {
        LinearLayout card=ui.card(content);
        boolean active=mcsCloudEnabled;
        String source=switch(mcsMappingSource){case "static"->"\u9759\u6001\u6620\u5c04";case "template-cache","template-cache(test)"->"\u52a8\u6001\u7f13\u5b58";case "unavailable"->"\u672a\u9002\u914d";default->"\u5f85\u68c0\u67e5";};
        card.addView(ui.text("MCS \u4e91\u7aef\u5373\u65f6\u6295\u9012",16,ui.ink,true));
        ui.space(card,6);
        card.addView(ui.text("\u8bbe\u5907\u7ea7\u529f\u80fd\uff0c\u51cf\u5c11 Normal \u6d88\u606f\u7684\u4e91\u7aef\u4f11\u7720\u5ef6\u8fdf\uff0c\u4fdd\u7559\u7cfb\u7edf Doze\u3002\u53ef\u80fd\u589e\u52a0\u6d41\u91cf\u4e0e\u8017\u7535\u3002",12,ui.muted,false));
        ui.space(card,4);
        card.addView(ui.text("MCS \u6620\u5c04\uff1a"+source,12,mcsMappingGood?ui.accent:ui.muted,false));
        card.addView(ui.text(active?(mcsMappingGood?"\u5df2\u5f00\u542f":"\u5df2\u5f00\u542f\uff0c\u5f85\u9002\u914d\uff0c\u4fdd\u7559\u539f\u751f\u884c\u4e3a"):"\u5df2\u5173\u95ed",12,active&&mcsMappingGood?ui.accent:ui.muted,true));
        ui.space(card,10);
        TextView b=ui.tonalButton(active?"\u5173\u95ed\u4e91\u7aef\u5373\u65f6\u6295\u9012":"\u5f00\u542f\u4e91\u7aef\u5373\u65f6\u6295\u9012",()->{
            if(!ready||mcsCloudSaving||(!active&&(!mcsMappingGood||scanning)))return;
            if(active){saveMcsCloud(false);return;}
            new android.app.AlertDialog.Builder(this)
                .setTitle("MCS \u4e91\u7aef\u5373\u65f6\u6295\u9012")
                .setMessage("\u5f71\u54cd\u8bbe\u5907\u5171\u4eab\u7684 FCM \u4e91\u7aef\u4f11\u7720\u72b6\u6001\uff0c\u5e76\u975e\u5355\u5e94\u7528\u8bbe\u7f6e\u3002\u53ef\u80fd\u589e\u52a0\u6d41\u91cf\u4e0e\u8017\u7535\uff0c\u542f\u7528\u540e\u6301\u7eed\u751f\u6548\uff1b\u672a\u9002\u914d\u7248\u672c\u4fdd\u7559\u539f\u751f\u884c\u4e3a\u3002")
                .setNegativeButton("\u53d6\u6d88",null)
                .setPositiveButton("\u5f00\u542f",(dialog,which)->saveMcsCloud(true))
                .show();
        });
        b.setEnabled(ready&&!mcsCloudSaving&&(active||(mcsMappingGood&&!scanning)));
        b.setAlpha(b.isEnabled()?1f:0.5f);
        card.addView(b,new LinearLayout.LayoutParams(-1,ui.dp(42)));
    }

    private void saveMcsCloud(boolean enabled) {
        if(!ready||prefs==null||mcsCloudSaving)return;
        mcsCloudSaving=true;
        SharedPreferences remote=prefs;
        XposedService bound=service;
        long generation=policyGeneration;
        policyWorker.execute(()->{
            boolean ok=false;
            try{ok=remote.edit().putBoolean(McsPolicy.ENABLED,enabled).commit();}catch(Throwable ignored){}
            boolean saved=ok;
            onUi(()->{
                mcsCloudSaving=false;
                if(generation!=policyGeneration||bound!=service)return;
                if(saved)mcsCloudEnabled=enabled;
                else Toast.makeText(this,"MCS \u8bbe\u7f6e\u4fdd\u5b58\u5931\u8d25",Toast.LENGTH_LONG).show();
                render(true);
            });
        });
    }

    private void buildAdaptationCard() {
        LinearLayout card = ui.card(content);

        LinearLayout head = ui.row();
        card.addView(head);
        LinearLayout titleCol = ui.column();
        titleCol.addView(ui.text("GMS 版本适配", 16, ui.ink, true));
        ui.space(titleCol, 2);
        titleCol.addView(ui.text("Queue 与 MCS 独立校验", 12, ui.muted, false));
        head.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1));

        head.addView(ui.ghostAction("详情 ›", ui.accent, this::showMappingDetails));

        ui.space(card, 12);

        LinearLayout infoBox = ui.column();
        infoBox.setBackground(ui.rounded(ui.surfaceSubtle, 14, 0));
        infoBox.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
        card.addView(infoBox);

        addKeyValueRow(infoBox, "GMS 版本", gmsLabel, true);
        addKeyValueRow(infoBox, "Queue 本地队列", queueAdaptationLabel(), true);
        addKeyValueRow(infoBox, "MCS 云端投递", mcsAdaptationLabel(), false);

        if (scanning || !scanGood || !mcsMappingGood) {
            ui.space(card, 10);
            String tipStr = scanning ? "正在后台校验 APK 指纹与 DEX 结构…" : "两项独立适配；未适配的功能保留原生行为。";
            TextView tip = ui.text(tipStr, 12, scanning ? ui.accent : ui.amber, false);
            tip.setBackground(ui.rounded(scanning ? ui.accentBg : ui.amberBg, 10, 0));
            tip.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
            card.addView(tip, new LinearLayout.LayoutParams(-1, -2));
        }

        ui.space(card, 12);

        boolean canScan = ready && !scanning;
        TextView scanBtn = scanGood && mcsMappingGood
            ? ui.tonalButton(scanning ? "扫描中…" : "重新扫描", () -> scanGms(true))
            : ui.primaryButton(scanning ? "扫描中…" : "立即扫描", () -> scanGms(true));
        scanBtn.setEnabled(canScan);
        scanBtn.setAlpha(canScan ? 1f : 0.45f);
        card.addView(scanBtn, new LinearLayout.LayoutParams(-1, ui.dp(44)));
    }

    private String queueAdaptationLabel() {
        if(!ready)return "待连接";
        if(scanning)return "检查中";
        if(scanGood)return "已适配 · "+("静态审计表".equals(mappingSource)?"内置映射":mappingSource);
        return scanTitle;
    }

    private String mcsAdaptationLabel() {
        if(!ready)return "待连接";
        if(scanning)return "检查中";
        if(mcsMappingGood)return switch(mcsMappingSource){
            case "static"->"已适配 · 内置映射";
            case "template-cache"->"已适配 · 动态缓存";
            case "template-cache(test)"->"已适配 · 动态缓存（测试）";
            default->"已适配";
        };
        if(mcsMappingRetry)return "检测失败";
        return "unchecked".equals(mcsMappingSource)?"待检查":"未适配";
    }

    private void addKeyValueRow(LinearLayout parent, String key, String value, boolean withDivider) {
        LinearLayout r = ui.row();
        r.setMinimumHeight(ui.dp(36));
        r.addView(ui.text(key, 13, ui.muted, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView v = ui.text(value, 13, ui.ink, true);
        v.setGravity(Gravity.END);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setMaxWidth(ui.dp(210));
        r.addView(v);
        parent.addView(r);
        if (withDivider) ui.dividerLine(parent, 0);
    }

    // ==================== Applications Page ====================

    private void buildApplicationsPage(FrameLayout pages) {
        applicationsPage = ui.column();
        pages.addView(applicationsPage, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout header = ui.row();
        header.setPadding(ui.dp(20), ui.dp(14), ui.dp(16), ui.dp(8));
        applicationsPage.addView(header);

        header.addView(ui.boldText("应用策略", 23, ui.ink), new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout helpBtn = ui.row();
        helpBtn.setBackground(ui.ripple(ui.surfaceSubtle, 99, ui.border));
        helpBtn.setPadding(ui.dp(10), ui.dp(6), ui.dp(12), ui.dp(6));
        helpBtn.setOnClickListener(v -> showPolicyHelp());
        helpBtn.addView(new UiKit.GlyphView(this, UiKit.GlyphView.HELP, ui.accent), new LinearLayout.LayoutParams(ui.dp(15), ui.dp(15)));
        ui.gap(helpBtn, 5);
        helpBtn.addView(ui.text("说明", 12.5f, ui.accent, true));
        header.addView(helpBtn);

        LinearLayout controls = ui.column();
        controls.setPadding(ui.dp(16), ui.dp(2), ui.dp(16), ui.dp(8));
        applicationsPage.addView(controls);

        policyBanner = ui.row();
        policyBanner.setBackground(ui.rounded(ui.amberBg, 12, 0));
        policyBanner.setPadding(ui.dp(12), ui.dp(9), ui.dp(12), ui.dp(9));
        policyBanner.addView(ui.text("LSPosed 未连接，当前配置为只读状态", 12, ui.amber, true));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.bottomMargin = ui.dp(10);
        controls.addView(policyBanner, blp);

        // Search + manual add row
        LinearLayout searchRow = ui.row();
        controls.addView(searchRow);

        LinearLayout searchBox = ui.row();
        searchBox.setBackground(ui.rounded(ui.surface, 14, ui.border));
        searchBox.setPadding(ui.dp(12), 0, ui.dp(6), 0);
        searchRow.addView(searchBox, new LinearLayout.LayoutParams(0, ui.dp(44), 1));

        searchBox.addView(new UiKit.GlyphView(this, UiKit.GlyphView.SEARCH, ui.muted), new LinearLayout.LayoutParams(ui.dp(17), ui.dp(17)));
        ui.gap(searchBox, 8);

        EditText searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setTextSize(14);
        searchInput.setTextColor(ui.ink);
        searchInput.setHintTextColor(ui.muted);
        searchInput.setHint("搜索应用名或包名");
        searchInput.setText(query);
        searchInput.setSelectAllOnFocus(false);
        searchBox.addView(searchInput, new LinearLayout.LayoutParams(0, -1, 1));

        clearSearchBtn = new FrameLayout(this);
        clearSearchBtn.setBackground(ui.ripple(Color.TRANSPARENT, 99, 0));
        clearSearchBtn.setContentDescription("清空搜索");
        clearSearchBtn.addView(new UiKit.GlyphView(this, UiKit.GlyphView.CLOSE, ui.muted), new FrameLayout.LayoutParams(ui.dp(15), ui.dp(15), Gravity.CENTER));
        clearSearchBtn.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        clearSearchBtn.setOnClickListener(v -> searchInput.setText(""));
        searchBox.addView(clearSearchBtn, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));

        ui.gap(searchRow, 8);

        addButton = new FrameLayout(this);
        addButton.setBackground(ui.ripple(ui.surface, 14, ui.border));
        addButton.setContentDescription("手动添加包名");
        addButton.addView(new UiKit.GlyphView(this, UiKit.GlyphView.PLUS, ui.accent), new FrameLayout.LayoutParams(ui.dp(19), ui.dp(19), Gravity.CENTER));
        addButton.setOnClickListener(v -> addPackage());
        searchRow.addView(addButton, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));

        ui.space(controls, 10);

        // Segmented filter + column labels
        LinearLayout metaRow = ui.row();
        controls.addView(metaRow);

        LinearLayout segment = ui.row();
        segment.setBackground(ui.rounded(ui.surfaceSubtle, 11, 0));
        segment.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));

        segAll = segmentItem("全部", () -> {
            if (selectedOnly) { selectedOnly = false; renderApps(); }
        });
        segSelected = segmentItem("已选", () -> {
            if (!selectedOnly) { selectedOnly = true; renderApps(); }
        });
        segment.addView(segAll);
        ui.gap(segment, 2);
        segment.addView(segSelected);

        LinearLayout segWrap = ui.row();
        segWrap.addView(segment);
        metaRow.addView(segWrap, new LinearLayout.LayoutParams(0, -2, 1));

        addColumnLabel(metaRow, "唤醒");
        addColumnLabel(metaRow, "即时");

        // List container
        FrameLayout holder = new FrameLayout(this);
        holder.setBackground(ui.rounded(ui.surface, 18, ui.border));
        holder.setClipToOutline(true);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, 0, 1);
        hp.leftMargin = ui.dp(16);
        hp.rightMargin = ui.dp(16);
        hp.bottomMargin = ui.dp(10);
        applicationsPage.addView(holder, hp);

        appList = new ListView(this);
        appList.setDivider(new ColorDrawable(ui.divider));
        appList.setDividerHeight(ui.dp(1));
        appList.setCacheColorHint(Color.TRANSPARENT);
        appList.setSelector(android.R.color.transparent);
        appList.setVerticalScrollBarEnabled(false);
        appList.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        appList.setItemsCanFocus(true);
        holder.addView(appList, new FrameLayout.LayoutParams(-1, -1));

        adapter = new AppAdapter();
        appList.setAdapter(adapter);

        emptyView = ui.text("没有匹配的应用", 13.5f, ui.muted, false);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(24));
        holder.addView(emptyView, new FrameLayout.LayoutParams(-1, -1));
        appList.setEmptyView(emptyView);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int n, int f) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int n) {
                query = s.toString();
                clearSearchBtn.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                renderApps();
            }
            @Override public void afterTextChanged(Editable x) {}
        });
    }

    private TextView segmentItem(String label, Runnable onClick) {
        TextView t = ui.text(label, 12, ui.muted, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private void addColumnLabel(LinearLayout row, String label) {
        TextView t = ui.text(label, 11.5f, ui.muted, true);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        row.addView(t, new LinearLayout.LayoutParams(ui.dp(SWITCH_COLUMN_DP), ui.dp(30)));
    }

    private void updateSummary() {
        if (segSelected != null) segSelected.setText("已选 · " + wake.size());
        if (dashboardWakeCount != null) dashboardWakeCount.setText(Integer.toString(wake.size()));
        if (dashboardNowCount != null) dashboardNowCount.setText(Integer.toString(now.size()));
    }

    private void updateSegmentStyle() {
        if (segAll == null || segSelected == null) return;
        segAll.setBackground(!selectedOnly ? ui.rounded(ui.surface, 8, ui.border) : null);
        segAll.setTextColor(!selectedOnly ? ui.accent : ui.muted);
        segSelected.setBackground(selectedOnly ? ui.rounded(ui.surface, 8, ui.border) : null);
        segSelected.setTextColor(selectedOnly ? ui.accent : ui.muted);
    }

    private void renderApps() {
        if (adapter == null) return;
        List<App> all = new ArrayList<>(apps);
        Set<String> known = new HashSet<>();
        for (App x : all) known.add(x.pkg);
        for (String p : wake) {
            if (!known.contains(p)) all.add(new App(p, p, null));
        }
        all.sort(Comparator.<App, Boolean>comparing(x -> !wake.contains(x.pkg))
            .thenComparing(App::label, String.CASE_INSENSITIVE_ORDER));

        String q = query.toLowerCase(Locale.ROOT).trim();
        visibleApps.clear();
        for (App app : all) {
            if (selectedOnly && !wake.contains(app.pkg)) continue;
            if (!q.isEmpty()
                && !app.label.toLowerCase(Locale.ROOT).contains(q)
                && !app.pkg.toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            visibleApps.add(app);
        }

        updateSummary();
        updateSegmentStyle();
        if (addButton != null) {
            addButton.setEnabled(ready);
            addButton.setAlpha(ready ? 1f : 0.45f);
        }
        if (policyBanner != null) {
            policyBanner.setVisibility(ready ? View.GONE : View.VISIBLE);
        }
        if (emptyView != null) {
            emptyView.setText(selectedOnly && q.isEmpty() ? "尚未启用任何应用策略" : "没有匹配的应用");
        }
        adapter.notifyDataSetChanged();
    }

    private void switchCell(LinearLayout row, UiKit.PillSwitch control) {
        FrameLayout cell = new FrameLayout(this);
        cell.addView(control, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        cell.setOnClickListener(v -> {
            if (control.isEnabled()) control.performClick();
        });
        row.addView(cell, new LinearLayout.LayoutParams(ui.dp(SWITCH_COLUMN_DP), ui.dp(64)));
    }

    private final class AppRow {
        final LinearLayout root, info;
        final ImageView icon;
        final TextView label, pkgView;
        final UiKit.PillSwitch w, n;
        App app;

        AppRow() {
            root = ui.row();
            root.setPadding(ui.dp(12), 0, ui.dp(4), 0);
            root.setLayoutParams(new AbsListView.LayoutParams(-1, ui.dp(64)));

            info = ui.row();
            info.setBackground(ui.ripple(Color.TRANSPARENT, 12, 0));
            info.setPadding(ui.dp(2), ui.dp(6), ui.dp(6), ui.dp(6));
            root.addView(info, new LinearLayout.LayoutParams(0, ui.dp(64), 1));

            icon = new ImageView(MainActivity.this);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            info.addView(icon, new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)));
            ui.gap(info, 11);

            LinearLayout texts = ui.column();
            label = ui.text("", 14.5f, ui.ink, true);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(label);
            ui.space(texts, 2);

            pkgView = ui.text("", 11.5f, ui.muted, false);
            pkgView.setSingleLine(true);
            pkgView.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(pkgView);

            info.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));

            w = ui.new PillSwitch(MainActivity.this);
            n = ui.new PillSwitch(MainActivity.this);
            switchCell(root, w);
            switchCell(root, n);

            info.setOnClickListener(v -> { if (app != null) showAppDetails(app); });
            root.setTag(this);
        }

        void bind(App value) {
            app = value;
            String pkg = app.pkg;
            w.setOnCheckedChangeListener(null);
            n.setOnCheckedChangeListener(null);

            icon.setImageDrawable(app.icon == null ? getDrawable(R.drawable.ic_app) : app.icon);
            label.setText(app.label);
            pkgView.setText(pkg);
            info.setContentDescription(app.label + "，查看应用信息");
            w.setContentDescription(app.label + " FCM 唤醒");
            n.setContentDescription(app.label + " 即时投递");

            boolean isWake = wake.contains(pkg);
            boolean isNow = now.contains(pkg);
            w.setChecked(isWake, false);
            n.setChecked(isNow, false);
            w.setEnabled(ready);
            n.setEnabled(ready && isWake);

            w.setOnCheckedChangeListener((v, on) -> {
                if (!ready) return;
                if (on) {
                    wake.add(pkg);
                } else {
                    wake.remove(pkg);
                    now.remove(pkg);
                }
                n.setOnCheckedChangeListener(null);
                n.setChecked(now.contains(pkg), true);
                n.setEnabled(ready && on);
                bindNow(n, pkg);
                updateSummary();
                save();
                if (selectedOnly && !on) renderApps();
            });
            bindNow(n, pkg);
        }
    }

    private void bindNow(UiKit.PillSwitch n, String pkg) {
        n.setOnCheckedChangeListener((v, on) -> {
            if (!ready) return;
            if (on && wake.contains(pkg)) now.add(pkg);
            else now.remove(pkg);
            if (save()) updateSummary();
        });
    }

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return visibleApps.size(); }
        @Override public App getItem(int pos) { return visibleApps.get(pos); }
        @Override public long getItemId(int pos) { return pos; }
        @Override public View getView(int pos, View recycled, ViewGroup parent) {
            AppRow holder = recycled != null && recycled.getTag() instanceof AppRow r ? r : new AppRow();
            holder.bind(getItem(pos));
            return holder.root;
        }
    }

    // ==================== Dialogs ====================

    private String nightLabel(NightFreezePolicy p) {
        return p.mode() == NightFreezePolicy.OFF ? "已禁用"
            : p.mode() == NightFreezePolicy.CUSTOM ? NightFreezePolicy.time(p.start()) + "–" + NightFreezePolicy.time(p.end())
            : "跟随系统";
    }

    private void showNightPolicy() {
        if (!ready || nightSaving) return;
        if (!"OS4.0.4.0.XPBCNXM".equals(android.os.Build.VERSION.INCREMENTAL)) {
            LinearLayout body = ui.column();
            body.addView(ui.text("当前 ROM 版本尚未完成 Night Freeze 适配，为保证稳定已保持系统原生策略。", 13.5f, ui.inkSecondary, false));
            final Dialog[] holder = new Dialog[1];
            TextView close = ui.primaryButton("知道了", () -> holder[0].dismiss());
            holder[0] = ui.createCardDialog("夜间冻结", "策略暂不可用", body, close);
            holder[0].show();
            return;
        }

        LinearLayout body = ui.column();
        int[] selectedMode = { night.mode() };
        int[] times = {
            night.mode() == NightFreezePolicy.CUSTOM ? night.start() : 60,
            night.mode() == NightFreezePolicy.CUSTOM ? night.end() : 360
        };

        String[][] options = {
            {"跟随系统", "沿用默认 23:00–08:00 时段"},
            {"自定义时段", "按你的作息设置开始与结束时间"},
            {"禁用 Night Freeze", "不再拦截新的夜间冻结请求"}
        };
        int[] modeValues = { NightFreezePolicy.SYSTEM, NightFreezePolicy.CUSTOM, NightFreezePolicy.OFF };
        LinearLayout[] optionViews = new LinearLayout[3];
        FrameLayout[] checkBadges = new FrameLayout[3];

        LinearLayout timePanel = ui.row();
        timePanel.setPadding(0, ui.dp(2), 0, ui.dp(8));
        TextView[] timeButtons = new TextView[2];
        String[] timeTitles = {"开始时间", "结束时间"};
        for (int i = 0; i < 2; i++) {
            final int j = i;
            LinearLayout box = ui.column();
            box.setBackground(ui.ripple(ui.surfaceSubtle, 14, ui.border));
            box.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
            box.addView(ui.text(timeTitles[i], 11.5f, ui.muted, true));
            ui.space(box, 4);
            timeButtons[i] = ui.boldText(NightFreezePolicy.time(times[i]), 18, ui.accent);
            box.addView(timeButtons[i]);
            box.setOnClickListener(v -> new TimePickerDialog(this, (view, h, min) -> {
                times[j] = h * 60 + min;
                timeButtons[j].setText(NightFreezePolicy.time(times[j]));
            }, times[j] / 60, times[j] % 60, true).show());
            timePanel.addView(box, new LinearLayout.LayoutParams(0, -2, 1));
            if (i == 0) ui.gap(timePanel, 10);
        }

        Runnable refreshOptions = () -> {
            for (int i = 0; i < 3; i++) {
                boolean active = (selectedMode[0] == modeValues[i]);
                optionViews[i].setBackground(ui.ripple(active ? ui.accentBg : ui.surfaceSubtle, 14, active ? ui.accent : 0));
                checkBadges[i].setBackground(ui.rounded(active ? ui.accent : ui.surface, 99, active ? 0 : ui.border));
                checkBadges[i].getChildAt(0).setVisibility(active ? View.VISIBLE : View.INVISIBLE);
            }
            timePanel.setVisibility(selectedMode[0] == NightFreezePolicy.CUSTOM ? View.VISIBLE : View.GONE);
        };

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout opt = ui.row();
            opt.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
            opt.setOnClickListener(v -> {
                selectedMode[0] = modeValues[idx];
                refreshOptions.run();
            });
            LinearLayout col = ui.column();
            col.addView(ui.text(options[i][0], 14, ui.ink, true));
            ui.space(col, 2);
            col.addView(ui.text(options[i][1], 12, ui.muted, false));
            opt.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            ui.gap(opt, 10);

            FrameLayout check = new FrameLayout(this);
            UiKit.GlyphView tick = new UiKit.GlyphView(this, UiKit.GlyphView.CHECK, ui.accentText);
            check.addView(tick, new FrameLayout.LayoutParams(ui.dp(13), ui.dp(13), Gravity.CENTER));
            opt.addView(check, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));

            optionViews[i] = opt;
            checkBadges[i] = check;
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, -2);
            olp.bottomMargin = ui.dp(8);
            body.addView(opt, olp);
        }
        body.addView(timePanel);
        refreshOptions.run();

        ui.space(body, 4);
        body.addView(ui.text("仅控制 Night Freeze 的新冻结请求，不影响睡眠断网、常规 Doze 或已冻结进程。保存后重启手机生效。", 12, ui.muted, false));

        final Dialog[] holder = new Dialog[1];
        LinearLayout footer = ui.row();
        footer.addView(ui.subtleButton("取消", () -> holder[0].dismiss()), new LinearLayout.LayoutParams(0, ui.dp(44), 1));
        ui.gap(footer, 10);
        footer.addView(ui.primaryButton("保存策略", () -> {
            if (selectedMode[0] == NightFreezePolicy.CUSTOM && times[0] == times[1]) {
                Toast.makeText(this, "开始和结束时间不能相同", Toast.LENGTH_SHORT).show();
                return;
            }
            NightFreezePolicy chosen = selectedMode[0] == NightFreezePolicy.OFF ? NightFreezePolicy.DISABLED
                : selectedMode[0] == NightFreezePolicy.CUSTOM ? NightFreezePolicy.custom(times[0], times[1])
                : NightFreezePolicy.NATIVE;
            holder[0].dismiss();
            saveNightPolicy(chosen);
        }), new LinearLayout.LayoutParams(0, ui.dp(44), 1));

        holder[0] = ui.createCardDialog("夜间冻结", "选择 Night Freeze 拦截模式", body, footer);
        holder[0].show();
    }

    private void saveNightPolicy(NightFreezePolicy selected) {
        if (!ready || prefs == null || nightSaving) return;
        if (night.equals(selected)) return;
        nightSaving = true;
        render(true);
        SharedPreferences remote = prefs;
        long generation = policyGeneration;
        policyWorker.execute(() -> {
            boolean ok = false;
            try { ok = remote.edit().putString(NightFreezePolicy.KEY, selected.encode()).commit(); } catch (Throwable ignored) {}
            boolean saved = ok;
            onUi(() -> {
                nightSaving = false;
                if (generation == policyGeneration && saved) {
                    night = selected;
                    Toast.makeText(this, "已保存，重启手机生效", Toast.LENGTH_LONG).show();
                } else if (!saved) {
                    Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show();
                }
                render(true);
            });
        });
    }

    private void showRuntimeDetails() {
        if (runtime == null) return;
        LinearLayout body = ui.column();
        var sorted = new TreeMap<>(runtime.signals);
        if (sorted.isEmpty()) {
            body.addView(ui.text("当前快照未采集到 Hook 信号记录。", 13, ui.muted, false));
        } else {
            for (var e : sorted.entrySet()) {
                LinearLayout item = ui.column();
                item.setBackground(ui.rounded(ui.surfaceSubtle, 12, 0));
                item.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
                ilp.bottomMargin = ui.dp(8);

                LinearLayout top = ui.row();
                top.addView(ui.text(e.getKey(), 13, ui.ink, true), new LinearLayout.LayoutParams(0, -2, 1));
                String st = e.getValue().state();
                boolean ok = "mounted".equals(st) || "ready".equals(st);
                top.addView(ui.statusBadge(st, ok ? ui.green : ui.amber, ok ? ui.greenBg : ui.amberBg, false));
                item.addView(top);

                if (!e.getValue().detail().isEmpty()) {
                    ui.space(item, 4);
                    TextView d = ui.text(e.getValue().detail(), 11.5f, ui.muted, false);
                    d.setTypeface(Typeface.MONOSPACE);
                    item.addView(d);
                }
                body.addView(item, ilp);
            }
        }
        final Dialog[] holder = new Dialog[1];
        TextView close = ui.primaryButton("关闭", () -> holder[0].dismiss());
        holder[0] = ui.createCardDialog("运行检测详情", "快照采集时间 " + observedAt, body, close);
        holder[0].show();
    }

    private void showMappingDetails() {
        LinearLayout body = ui.column();

        LinearLayout kvBox = ui.column();
        kvBox.setBackground(ui.rounded(ui.surfaceSubtle, 14, 0));
        kvBox.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
        addKeyValueRow(kvBox, "Google Play 服务", gmsLabel, true);
        addKeyValueRow(kvBox, "VersionCode", gmsCode, true);
        addKeyValueRow(kvBox, "Queue 本地队列", queueAdaptationLabel(), true);
        addKeyValueRow(kvBox, "MCS 云端投递", mcsAdaptationLabel(), false);
        body.addView(kvBox);

        ui.space(body, 10);
        body.addView(ui.text("Queue："+scanDetail, 13, ui.inkSecondary, false));
        ui.space(body, 8);
        body.addView(ui.text("MCS："+(mcsMappingDetail.isEmpty()?"待检查":mcsMappingDetail), 13, ui.inkSecondary, false));
        ui.space(body, 8);
        body.addView(ui.text(GmsCompatibility.SUMMARY, 12, ui.muted, false));
        ui.space(body, 8);
        body.addView(ui.text("自动适配：监听 GMS 更新事件并配合低频后台检查（受系统调度约束）。", 12, ui.muted, false));

        final Dialog[] holder = new Dialog[1];
        LinearLayout footer = ui.column();

        if (android.os.Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            TextView notifyBtn = ui.tonalButton("启用适配异常提醒", () -> {
                holder[0].dismiss();
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 73003);
            });
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, ui.dp(42));
            nlp.bottomMargin = ui.dp(8);
            footer.addView(notifyBtn, nlp);
        }

        if (BuildConfig.DEBUG && cacheReady && ready && !scanning) {
            TextView dbgBtn = ui.subtleButton(preferDynamic ? "结束动态缓存测试" : "测试动态缓存", () -> {
                holder[0].dismiss();
                toggleDynamic();
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, ui.dp(42));
            dlp.bottomMargin = ui.dp(8);
            footer.addView(dbgBtn, dlp);
        }

        footer.addView(ui.primaryButton("关闭", () -> holder[0].dismiss()), new LinearLayout.LayoutParams(-1, ui.dp(44)));
        holder[0] = ui.createCardDialog("GMS 适配详情", "指纹校验与映射来源", body, footer);
        holder[0].show();
    }

    private void showPolicyHelp() {
        LinearLayout body = ui.column();
        addHelpBlock(body, "FCM 唤醒", "允许指定应用接收 GMS 广播并按需启动或临时解冻。");
        addHelpBlock(body, "即时投递", "仅对符合条件的普通优先级 FCM 消息绕过延迟队列，不改动消息优先级或载荷。");
        addHelpBlock(body, "依赖关系", "即时投递是唤醒的子集。关闭唤醒会同步关闭即时投递；点击应用项可查看并复制完整包名。");

        final Dialog[] holder = new Dialog[1];
        TextView close = ui.primaryButton("知道了", () -> holder[0].dismiss());
        holder[0] = ui.createCardDialog("应用策略说明", null, body, close);
        holder[0].show();
    }

    private void addHelpBlock(LinearLayout parent, String title, String desc) {
        LinearLayout box = ui.column();
        box.setBackground(ui.rounded(ui.surfaceSubtle, 12, 0));
        box.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        box.addView(ui.text(title, 13.5f, ui.ink, true));
        ui.space(box, 3);
        box.addView(ui.text(desc, 12.5f, ui.inkSecondary, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = ui.dp(8);
        parent.addView(box, lp);
    }

    private void showAppDetails(App app) {
        LinearLayout body = ui.column();
        LinearLayout head = ui.row();
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(app.icon == null ? getDrawable(R.drawable.ic_app) : app.icon);
        head.addView(icon, new LinearLayout.LayoutParams(ui.dp(42), ui.dp(42)));
        ui.gap(head, 12);
        LinearLayout info = ui.column();
        info.addView(ui.text(app.label, 15.5f, ui.ink, true));
        ui.space(info, 2);
        String st = now.contains(app.pkg) ? "已启用唤醒与即时投递"
            : wake.contains(app.pkg) ? "已启用 FCM 唤醒" : "未启用策略";
        info.addView(ui.text(st, 12, ui.muted, false));
        head.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(head);

        ui.space(body, 12);
        TextView pkgBox = ui.text(app.pkg, 12.5f, ui.inkSecondary, false);
        pkgBox.setTypeface(Typeface.MONOSPACE);
        pkgBox.setBackground(ui.rounded(ui.surfaceSubtle, 12, 0));
        pkgBox.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        body.addView(pkgBox, new LinearLayout.LayoutParams(-1, -2));

        final Dialog[] holder = new Dialog[1];
        LinearLayout footer = ui.row();
        footer.addView(ui.subtleButton("关闭", () -> holder[0].dismiss()), new LinearLayout.LayoutParams(0, ui.dp(44), 1));
        ui.gap(footer, 10);
        footer.addView(ui.primaryButton("复制包名", () -> {
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("package", app.pkg));
                Toast.makeText(this, "已复制包名", Toast.LENGTH_SHORT).show();
            }
            holder[0].dismiss();
        }), new LinearLayout.LayoutParams(0, ui.dp(44), 1));

        holder[0] = ui.createCardDialog("应用信息", null, body, footer);
        holder[0].show();
    }

    private void addPackage() {
        if (!ready) return;
        LinearLayout body = ui.column();
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(14);
        input.setTextColor(ui.ink);
        input.setHintTextColor(ui.muted);
        input.setHint("例如 com.example.app");
        input.setBackground(ui.rounded(ui.surfaceSubtle, 12, ui.border));
        input.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        body.addView(input, new LinearLayout.LayoutParams(-1, -2));

        ui.space(body, 8);
        body.addView(ui.text("添加后默认开启该包名的 FCM 唤醒策略，可在列表中继续开启即时投递。", 12, ui.muted, false));

        final Dialog[] holder = new Dialog[1];
        LinearLayout footer = ui.row();
        footer.addView(ui.subtleButton("取消", () -> holder[0].dismiss()), new LinearLayout.LayoutParams(0, ui.dp(44), 1));
        ui.gap(footer, 10);
        footer.addView(ui.primaryButton("添加", () -> {
            String pkg = input.getText().toString().trim();
            if (!pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
                || pkg.equals(getPackageName())
                || pkg.equals("com.google.android.gms")) {
                Toast.makeText(this, "无效或不支持的包名", Toast.LENGTH_SHORT).show();
                return;
            }
            wake.add(pkg);
            holder[0].dismiss();
            if (save()) render(true);
        }), new LinearLayout.LayoutParams(0, ui.dp(44), 1));

        holder[0] = ui.createCardDialog("手动添加包名", "适用于无桌面图标的后台应用", body, footer);
        holder[0].show();
    }
}
