package linuxime.fcitx;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** The subset of the Fcitx portal used by the game, also implemented by headless tests. */
public interface InputContext {
    void setOnCommit(Consumer<String> callback);
    void setOnPreedit(BiConsumer<String, Integer> callback);
    void setOnUi(Consumer<FcitxClient.UiState> callback);
    void setOnFocusOut(Runnable callback);
    boolean connect();
    boolean focusIn();
    void focusOut();
    void reset();
    void setCursorRect(int x, int y, int width, int height);
    String currentIM();
    boolean processKeyEvent(int key, int scan, int state, boolean release, int time);
}
