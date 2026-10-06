package dev.game4x.desktop;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;

public final class DesktopLauncher {

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("strategy-4x prototype");
        config.setWindowedMode(1280, 800);
        config.useVsync(true);
        new Lwjgl3Application(new PrototypeGame(), config);
    }
}
