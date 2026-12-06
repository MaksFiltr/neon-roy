package ru.kubiks.blockpuzzle;

import android.app.Application;
import android.util.Log;

import io.appmetrica.analytics.AppMetrica;
import io.appmetrica.analytics.AppMetricaConfig;

/**
 * Аналитика AppMetrica: события игры и отчёты об ошибках JS.
 *
 * КАК ВКЛЮЧИТЬ: создай приложение в appmetrica.yandex.ru →
 * Настройки → Основное → «Ключ API (API key)» и вставь его в API_KEY ниже.
 * Пока стоит заглушка, аналитика просто выключена — игра работает как обычно.
 */
public final class Metrica {

    private static final String API_KEY = "00000000-0000-0000-0000-000000000000"; // ← вставь ключ приложения «Кубикс» из AppMetrica
    private static final String TAG = "Metrica";
    private static boolean on = false;

    private Metrica() {}

    /** Вызывается один раз из App.onCreate(). */
    public static void init(Application app) {
        if (API_KEY.startsWith("00000000")) {
            Log.i(TAG, "AppMetrica выключена: не задан API_KEY");
            return;
        }
        try {
            AppMetricaConfig config = AppMetricaConfig.newConfigBuilder(API_KEY)
                    .withSessionTimeout(30)
                    .build();
            AppMetrica.activate(app, config);
            on = true;
        } catch (Throwable t) {
            Log.w(TAG, "AppMetrica init failed", t);
        }
    }

    /** Событие из игры: name = game_start / game_over / level_done / booster / revive / ad / daily. */
    public static void event(String name, String json) {
        if (!on || name == null) return;
        try {
            if (json == null || json.isEmpty() || "{}".equals(json)) AppMetrica.reportEvent(name);
            else AppMetrica.reportEvent(name, json);
        } catch (Throwable t) {
            Log.w(TAG, "reportEvent failed", t);
        }
    }

    /** Ошибка JavaScript в игре. Группируем по тексту ошибки без номера строки. */
    public static void jsError(String msg, String stack) {
        if (msg == null) msg = "unknown";
        Log.w(TAG, "JS: " + msg);
        if (!on) return;
        try {
            int at = msg.indexOf(" @");
            String group = (at > 0 ? msg.substring(0, at) : msg);
            if (group.length() > 80) group = group.substring(0, 80);
            String text = msg + (stack != null && !stack.isEmpty() ? "\n" + stack : "");
            AppMetrica.reportError("js: " + group, text);
        } catch (Throwable t) {
            Log.w(TAG, "reportError failed", t);
        }
    }
}
