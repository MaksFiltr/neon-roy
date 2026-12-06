package ru.kubiks.blockpuzzle;

import android.app.Application;

/** Класс приложения: AppMetrica нужно запускать именно здесь, до открытия экрана игры. */
public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Metrica.init(this);
    }
}
