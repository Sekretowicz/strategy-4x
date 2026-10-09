package dev.game4x.desktop;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;

public final class DesktopLauncher {

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("strategy-4x prototype");
        // -Ds4x.window=1920x1080 — размер окна: раскладку под широкий экран проверяют им.
        String[] window = System.getProperty("s4x.window", "1280x800").split("x");
        config.setWindowedMode(Integer.parseInt(window[0].trim()), Integer.parseInt(window[1].trim()));
        config.useVsync(true);
        new Lwjgl3Application(new PrototypeGame(), config);
    }
}
