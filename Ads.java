package ru.kubiks.blockpuzzle;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.yandex.mobile.ads.common.*;
import com.yandex.mobile.ads.interstitial.*;
import com.yandex.mobile.ads.rewarded.*;

/**
 * Реклама Yandex Mobile Ads (РСЯ).
 *
 * ЧТО ПОМЕНЯТЬ ПЕРЕД ВЫПУСКОМ:
 * замени два ID ниже на свои рекламные блоки из РСЯ (вида "R-M-1234567-1").
 * Пока стоят демо-блоки:
 *  - в отладочной сборке показывается тестовая реклама;
 *  - в отладочной сборке показываются тестовые блоки Яндекса, в релизной — боевые блоки РСЯ.
 */
final class Ads {

    /** Боевые блоки РСЯ «Кубикса» — показываются только в релизной (подписанной) сборке. */
    static final String INTERSTITIAL_ID_RELEASE = "R-M-20600797-1";
    static final String REWARDED_ID_RELEASE = "R-M-20600797-2";
    /** Тестовые блоки Яндекса — в отладочной сборке (▶ Run), чтобы случайно не кликать по своей настоящей рекламе. */
    static final String INTERSTITIAL_ID_DEMO = "demo-interstitial-yandex";
    static final String REWARDED_ID_DEMO = "demo-rewarded-yandex";

    /** Не чаще одной межстраничной рекламы за этот интервал. */
    private static final long INTERSTITIAL_MIN_GAP_MS = 90_000;
    private static final long RETRY_MS = 30_000;

    interface Done {
        void done(boolean rewarded);
    }

    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final boolean enabled;
    private final String interstitialId;
    private final String rewardedId;

    private InterstitialAdLoader interstitialLoader;
    private RewardedAdLoader rewardedLoader;
    private InterstitialAd interstitialAd;
    private RewardedAd rewardedAd;
    private boolean interstitialLoading;
    private boolean rewardedLoading;
    private long lastInterstitial;
    private boolean destroyed;

    Ads(Activity activity) {
        this.activity = activity;
        boolean debuggable = (activity.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        interstitialId = debuggable ? INTERSTITIAL_ID_DEMO : INTERSTITIAL_ID_RELEASE;
        rewardedId = debuggable ? REWARDED_ID_DEMO : REWARDED_ID_RELEASE;
        enabled = true;
        if (!enabled) return;
        lastInterstitial = SystemClock.elapsedRealtime();
        YandexAds.initialize(activity, () -> {
            if (destroyed) return;
            interstitialLoader = new InterstitialAdLoader(activity);
            rewardedLoader = new RewardedAdLoader(activity);
            loadInterstitial();
            loadRewarded();
        });
    }

    boolean isEnabled() {
        return enabled;
    }

    // ---------- загрузка ----------

    private void loadInterstitial() {
        if (destroyed || interstitialLoader == null || interstitialLoading || interstitialAd != null) return;
        interstitialLoading = true;
        AdRequest request = new AdRequest.Builder(interstitialId).build();
        interstitialLoader.loadAd(request, new InterstitialAdLoadListener() {
            public void onAdLoaded(InterstitialAd ad) {
                interstitialLoading = false;
                interstitialAd = ad;
            }

            public void onAdFailedToLoad(AdRequestError error) {
                interstitialLoading = false;
                handler.postDelayed(Ads.this::loadInterstitial, RETRY_MS);
            }
        });
    }

    private void loadRewarded() {
        if (destroyed || rewardedLoader == null || rewardedLoading || rewardedAd != null) return;
        rewardedLoading = true;
        AdRequest request = new AdRequest.Builder(rewardedId).build();
        rewardedLoader.loadAd(request, new RewardedAdLoadListener() {
            public void onAdLoaded(RewardedAd ad) {
                rewardedLoading = false;
                rewardedAd = ad;
            }

            public void onAdFailedToLoad(AdRequestError error) {
                rewardedLoading = false;
                handler.postDelayed(Ads.this::loadRewarded, RETRY_MS);
            }
        });
    }

    // ---------- показ (вызывать с главного потока) ----------

    void showInterstitial(Done done) {
        long now = SystemClock.elapsedRealtime();
        final InterstitialAd ad = interstitialAd;
        if (!enabled || ad == null || now - lastInterstitial < INTERSTITIAL_MIN_GAP_MS) {
            done.done(false);
            loadInterstitial();
            return;
        }
        interstitialAd = null;
        final boolean[] finished = {false};
        ad.setAdEventListener(new InterstitialAdEventListener() {
            public void onAdShown() {
                lastInterstitial = SystemClock.elapsedRealtime();
            }

            public void onAdFailedToShow(AdError error) {
                finish();
            }

            public void onAdDismissed() {
                finish();
            }

            public void onAdClicked() {
            }

            public void onAdImpression(ImpressionData data) {
            }

            public void onImpression(ImpressionData data) {
            }

            private void finish() {
                if (finished[0]) return;
                finished[0] = true;
                ad.setAdEventListener(null);
                done.done(false);
                loadInterstitial();
            }
        });
        ad.show(activity);
    }

    void showRewarded(Done done) {
        final RewardedAd ad = rewardedAd;
        if (!enabled || ad == null) {
            done.done(false);
            loadRewarded();
            return;
        }
        rewardedAd = null;
        final boolean[] state = {false, false}; // [наградили, завершили]
        ad.setAdEventListener(new RewardedAdEventListener() {
            public void onAdShown() {
            }

            public void onAdFailedToShow(AdError error) {
                finish();
            }

            public void onAdDismissed() {
                finish();
            }

            public void onAdClicked() {
            }

            public void onAdImpression(ImpressionData data) {
            }

            public void onImpression(ImpressionData data) {
            }

            public void onRewarded(Reward reward) {
                state[0] = true;
            }

            private void finish() {
                if (state[1]) return;
                state[1] = true;
                ad.setAdEventListener(null);
                done.done(state[0]);
                loadRewarded();
            }
        });
        ad.show(activity);
    }

    void destroy() {
        destroyed = true;
        handler.removeCallbacksAndMessages(null);
        if (interstitialAd != null) interstitialAd.setAdEventListener(null);
        if (rewardedAd != null) rewardedAd.setAdEventListener(null);
        interstitialAd = null;
        rewardedAd = null;
        interstitialLoader = null;
        rewardedLoader = null;
    }
}
