package studio.synapse.tokenscode;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.*;
import java.io.ByteArrayInputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.json.JSONObject;

@SuppressWarnings("deprecation")
public final class Main extends Activity {
    private static final int BG = 0xff0b1718, SURFACE = 0xff192a2b, INK = 0xfff0f7f4,
            MINT = 0xffadffcb, MUTED = 0xffaac0b9, WARN = 0xffffce9c;
    private static final String PC = "computer";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private LinearLayout body;
    private Account store;
    private WebView web;
    private int epoch;
    private long deadline, checked;
    private String session, pending;
    private JSONObject profile;
    private boolean foreground, pairing;
    private TextView status;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        setContentView(root);
        store = new Account(this);
        page("Tokens Code", "Проверяем вход…");
        worker.execute(() -> {
            try {
                String saved = store.read();
                ui.post(() -> {
                    session = saved;
                    if (saved == null) welcome(""); else refresh();
                });
            } catch (Exception e) {
                ui.post(() -> forget("Войдите заново. Предыдущий ключ можно отозвать в кабинете."));
            }
        });
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private GradientDrawable box(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(15));
        return bg;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private void add(LinearLayout group, View view, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin = dp(top);
        group.addView(view, lp);
    }
    private TextView text(LinearLayout group, String value, int size, int color, int top, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setLineSpacing(dp(2), 1);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        add(group, t, top);
        return t;
    }
    private void note(String value) { text(body, value, 15, MUTED, 10, false); }
    private Button button(String value, boolean primary, Runnable fn) {
        Button b = new Button(this);
        b.setText(value);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setMinHeight(dp(54));
        b.setTextColor(primary ? BG : INK);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x443c9680), box(primary ? MINT : SURFACE), null));
        b.setPadding(dp(13),dp(10),dp(13),dp(10));
        b.setOnClickListener(v -> fn.run());
        add(body,b,primary ? 23 : 10);
        return b;
    }
    private void page(String title, String detail) {
        epoch++;
        pairing = false;
        closeWeb();
        root.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(scroll);
        body = column();
        int side = Math.max(dp(22), (getResources().getDisplayMetrics().widthPixels - dp(560))/2);
        body.setPadding(side,dp(22),side,dp(36));
        scroll.addView(body);
        text(body,"〈 〉   TOKENS   /   CODE",13,MINT,0,true).setLetterSpacing(.10f);
        text(body,title,30,INK,30,true);
        if (!detail.isEmpty()) note(detail);
    }
    private LinearLayout card() {
        LinearLayout panel = column();
        panel.setBackground(box(SURFACE));
        panel.setPadding(dp(18),dp(16),dp(18),dp(18));
        add(body,panel,22);
        return panel;
    }
    private void browser(String path) {
        try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(Account.SITE + path))); }
        catch (Exception ignored) { toast("Для входа нужен браузер"); }
    }
    private void toast(String msg) { Toast.makeText(this,msg,Toast.LENGTH_LONG).show(); }
    private void welcome(String message) {
        pending = null;
        page("Ваш компьютер\nна связи", "Управляйте задачами с телефона. Проекты и агенты работают на вашем ПК.");
        if (!message.isEmpty()) text(body,message,15,WARN,16,false);
        LinearLayout info = card();
        text(info,"12 000 тестовых токенов",20,MINT,0,true);
        text(info,"При первой привязке аккаунта. Тест проверяет списания без обращения к модели.",15,INK,8,false);
        button("Войти в Tokens   →",true,() -> begin(false));
        button("Создать аккаунт",false,() -> begin(true));
        note("Для работы в компании войдите с учётной записью, которую выдал администратор.");
        note("Пароль вводится только на сайте Tokens в браузере телефона.");
    }

    private void request(String action, String secret, Consumer<JSONObject> ok, Consumer<Integer> fail) {
        int id = epoch;
        worker.execute(() -> {
            try {
                JSONObject result = Account.post(action,secret);
                ui.post(() -> {
                    if (epoch == id) ok.accept(result);
                    else if (action.equals("redeem") && result.has("token") && !worker.isShutdown()) {
                        worker.execute(() -> {
                            try { Account.post("logout", result.optString("token")); }
                            catch (Exception ignored) {}
                        });
                    }
                });
            } catch (Exception e) {
                int code = e instanceof Account.Status ? ((Account.Status)e).code : 0;
                ui.post(() -> { if (epoch == id) fail.accept(code); });
            }
        });
    }

    private String error(int code) {
        if (code == 429) return "Слишком много попыток. Попробуйте позже.";
        if (code == 409) return "Достигнут лимит ключей. Отзовите старый ключ в кабинете.";
        if (code == 410) return "Код истёк. Запросите новый.";
        return "Не удалось связаться с Tokens. Проверьте интернет и повторите попытку.";
    }

    private void begin(boolean register) {
        page("Подключаем телефон","Получаем одноразовый код…");
        request("start", null, data -> {
            pending = data.optString("secret");
            deadline = SystemClock.elapsedRealtime() + data.optInt("ttl",600) * 1000L;
            page("Подтвердите вход", "Запомните код. Введите его на сайте Tokens и вернитесь в приложение.");
            LinearLayout panel = card();
            TextView code = text(panel,data.optString("code"),32,MINT,0,true);
            code.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
            code.setGravity(Gravity.CENTER);
            code.setLetterSpacing(.08f);
            status = text(panel,"Код действует 10 минут",14,MUTED,7,false);
            status.setGravity(Gravity.CENTER);
            button(register ? "Регистрация в браузере   ↗" : "Войти в браузере   ↗",true,
                    () -> browser("/user/" + (register ? "register" : "login") + "?destination=/tokens/connect"));
            button("Я уже вошёл на сайт",false,() -> browser("/tokens/connect"));
            button("Отмена",false,() -> welcome(""));
            note("Адрес сайта\n" + Account.SITE + "\n\nНикому не сообщайте код.");
            poll(epoch);
        }, why -> welcome(error(why)));
    }

    private void poll(int id) {
        if (epoch != id || pending == null) return;
        if (SystemClock.elapsedRealtime() >= deadline) { welcome(error(410)); return; }
        if (!foreground) { ui.postDelayed(() -> poll(id),3000); return; }
        request("redeem", pending, data -> {
            if (data.optBoolean("pending")) {
                status.setText("Ожидаем подтверждения на сайте");
                ui.postDelayed(() -> poll(id),5000);
            } else if (data.has("token")) {
                session = data.optString("token");
                pending = null;
                String key = session;
                page("Подключаем телефон","Сохраняем ключ на устройстве…");
                int current = epoch;
                worker.execute(() -> {
                    try {
                        store.save(key);
                        ui.post(() -> { if (epoch == current) refresh(); });
                    } catch (Exception failure) {
                        try { Account.post("logout",key); } catch (Exception ignored) {}
                        ui.post(() -> {
                            if (epoch == current) forget("Не удалось сохранить ключ. Проверьте раздел устройств на сайте.");
                        });
                    }
                });
            } else welcome(error(0));
        }, why -> {
            if (why == 410 || why == 409 || why == 429) welcome(error(why));
            else {
                status.setText("Нет связи. Повторим через 5 секунд");
                ui.postDelayed(() -> poll(id),5000);
            }
        });
    }

    private void refresh() {
        page("Ваш аккаунт","Проверяем доступ…");
        validate(this::home);
    }
    private void validate(Runnable success) {
        request("account",session, data -> {
            profile = data;
            checked = SystemClock.elapsedRealtime();
            success.run();
        }, why -> {
            if (why == 401 || why == 403) { forget("Доступ отозван или истёк. Войдите заново."); return; }
            page("Проверка доступа",error(why));
            button("Повторить",true,this::refresh);
            button("Выйти",false,this::confirmExit);
        });
    }
    private void home() {
        String company = profile.isNull("company") ? "Личный аккаунт" : profile.optString("company");
        page(profile.optString("account"), company + "   ·   Android");
        LinearLayout panel = card();
        text(panel,"Тестовый баланс",14,MUTED,0,false);
        long amount = profile.optLong("balance");
        java.text.NumberFormat decimal = java.text.NumberFormat.getInstance(Locale.forLanguageTag("ru"));
        decimal.setMinimumFractionDigits(4);
        decimal.setMaximumFractionDigits(6);
        text(panel,decimal.format(amount / 1000000.0) + " $",30,MINT,4,true);
        long tests = amount / Math.max(1,profile.optLong("perRequest"));
        text(panel,tests + " × " + profile.optInt("tokens") + " токенов  ·  без генерации",14,INK,4,false);
        String pc = store.prefs.getString(PC,null);
        if (pc != null) {
            button("Открыть компьютер   →",true,() -> validate(() -> open(Pair.saved(pc))));
            note(pc);
            button("Забыть компьютер",false,() -> unlink(this::home));
        } else {
            button("Подключить компьютер   →",true,this::connect);
            note("На ПК откройте Tokens Code и создайте ссылку в разделе Sharing & access.");
        }
        text(body,"Личный кабинет",21,INK,25,true);
        button("Пакеты и заказы   ↗",false,() -> browser("/angular#billing"));
        button("Журнал запросов   ↗",false,() -> browser("/angular#logs"));
        button("Устройства и ключи   ↗",false,() -> browser("/angular#keys"));
        button("Обновить баланс",false,this::refresh);
        button("Выйти из аккаунта",false,this::confirmExit);
        note("Ключ этого телефона   ••••" + profile.optString("suffix") +
                "\nДля генерации настройте провайдера на ПК.");
    }
    private void confirmExit() {
        new AlertDialog.Builder(this).setTitle("Выйти из Tokens?")
                .setMessage("Ключ Android будет отозван, подключение на телефоне удалено. Сеанс компьютера можно отозвать в Sharing & access на ПК.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Выйти",(d,w) -> {
                    page("Выход","Отзываем ключ…");
                    request("logout",session, result -> forget(""), why -> {
                        if (why == 401 || why == 403) { forget(""); return; }
                        page("Ключ пока активен",error(why));
                        button("Повторить",true,this::confirmExit);
                        button("Удалить только с телефона",false,
                                () -> forget("Отзовите ключ Android в кабинете на сайте."));
                    });
                }).show();
    }

    private void forget(String reason) {
        session = pending = null;
        profile = null;
        store.prefs.edit().clear().commit();
        unlink(() -> welcome(reason));
    }
    private void unlink(Runnable then) {
        page("Устройства","Удаляем данные компьютера…");
        store.prefs.edit().remove(PC).commit();
        WebView empty = new WebView(this);
        empty.clearCache(true);
        empty.destroy();
        WebStorage.getInstance().deleteAllData();
        WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword();
        CookieManager.getInstance().removeAllCookies(done -> {
            CookieManager.getInstance().flush();
            if (!isDestroyed()) then.run();
        });
    }

    private EditText field(String hint, boolean secret) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setSingleLine(true);
        input.setSaveEnabled(false);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setTextSize(15);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_URI));
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setMinHeight(dp(54));
        add(body,input,9);
        return input;
    }

    private void connect() {
        page("Подключить ПК","В Tokens Code на ПК откройте Settings → Sharing & access. Включите Network access и выберите Create Link.");
        pairing = true;
        button("Сканировать QR-код",true,this::camera);
        text(body,"Или вручную",20,INK,26,true);
        note("Вставьте ссылку целиком либо укажите адрес со схемой и одноразовый пароль.");
        EditText address = field("Ссылка или https://адрес:порт",true);
        EditText pass = field("Пароль для адреса без кода",true);
        button("Проверить адрес",false,() -> {
            String input = address.getText().toString();
            String credential = pass.getText().toString();
            address.getText().clear();
            pass.getText().clear();
            pair(input,credential);
        });
        note("Нужен работающий ПК в вашей сети или защищённый HTTPS-адрес. Пароль от Tokens здесь не используется.");
        button("Назад",false,this::home);
    }

    private void camera() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startActivityForResult(new Intent(this,Scan.class),22);
        } else requestPermissions(new String[]{Manifest.permission.CAMERA},21);
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (code == 21 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED && session != null) camera();
        else toast("Можно вставить ссылку вручную.");
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request == 22 && result == RESULT_OK && data != null && session != null)
            pair(data.getStringExtra("value"),"");
    }
    private void pair(String value, String password) {
        try {
            Pair pair = Pair.parse(value,password);
            String warning = pair.local
                    ? "Соединение HTTP не зашифровано. Используйте только свою доверенную локальную сеть или VPN."
                    : "Сверьте адрес с компьютером. Открывайте только своё рабочее пространство.";
            new AlertDialog.Builder(this).setTitle("Подключить компьютер?")
                    .setMessage(pair.origin + "\n\n" + warning)
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Подключить", (d,w) -> {
                        if (session != null) validate(() -> open(pair));
                    }).show();
        } catch (Exception e) {
            toast("Проверьте ссылку из Create Link. Для HTTP нужен локальный IPv4-адрес.");
        }
    }

    private void open(Pair pc) {
        epoch++;
        closeWeb();
        root.removeAllViews();
        LinearLayout shell = column();
        root.addView(shell);
        LinearLayout bar = new LinearLayout(this);
        add(shell,bar,0);
        Button back = new Button(this, null, android.R.attr.borderlessButtonStyle);
        back.setText("‹  Аккаунт");
        back.setAllCaps(false);
        back.setTextColor(MINT);
        back.setOnClickListener(v -> refresh());
        bar.addView(back);
        TextView host = new TextView(this);
        host.setText(pc.origin);
        host.setTextColor(MUTED);
        host.setSingleLine(true);
        host.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        host.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        host.setPadding(dp(6),0,dp(14),0);
        bar.addView(host,new LinearLayout.LayoutParams(0,-1,1));
        WebView app = web = new WebView(this);
        shell.addView(app,new LinearLayout.LayoutParams(-1,0,1));
        app.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        app.setBackgroundColor(BG);
        app.setSaveEnabled(false);
        ProgressBar loading = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        shell.addView(loading,1,new LinearLayout.LayoutParams(-1,dp(3)));
        app.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage message) { return true; }
            @Override public void onProgressChanged(WebView view, int value) {
                loading.setProgress(value);
                loading.setVisibility(value < 100 ? View.VISIBLE : View.GONE);
            }
        });
        WebSettings settings = app.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setGeolocationEnabled(false);
        settings.setDomStorageEnabled(true);
        settings.setJavaScriptEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptThirdPartyCookies(app,false);
        app.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r) {
                return !pc.allows(r.getUrl().toString());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r) {
                if (pc.allows(r.getUrl().toString())) return null;
                return new WebResourceResponse("text/plain","utf-8",403,"Blocked",
                        java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageFinished(WebView v,String url) {
                if (web != v || !pc.allows(url)) return;
                v.clearHistory();
                CookieManager.getInstance().flush();
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame() && v == web)
                    toast("Компьютер недоступен. Проверьте адрес, сеть и запуск Tokens Code на ПК.");
            }
        });
        store.prefs.edit().putString(PC,pc.origin).apply();
        app.loadUrl(pc.link);
        int id = epoch;
        ui.postDelayed(new Runnable() {
            public void run() {
                if (epoch != id || web == null) return;
                if (foreground) validate(() -> {});
                ui.postDelayed(this,60000);
            }
        },60000);
    }

    private void closeWeb() {
        if (web == null) return;
        WebView old = web;
        web = null;
        old.stopLoading();
        ((ViewGroup)old.getParent()).removeView(old);
        old.destroy();
    }
    @Override public void onBackPressed() {
        if (web != null) refresh();
        else if (pending != null) welcome("");
        else if (profile != null && pairing) home();
        else super.onBackPressed();
    }
    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (web != null) web.onResume();
        if (session != null && profile != null && SystemClock.elapsedRealtime() - checked > 30000)
            validate(() -> {});
    }
    @Override protected void onPause() {
        foreground = false;
        if (web != null) web.onPause();
        super.onPause();
    }
    @Override protected void onDestroy() {
        epoch++;
        worker.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        closeWeb();
        super.onDestroy();
    }
}
