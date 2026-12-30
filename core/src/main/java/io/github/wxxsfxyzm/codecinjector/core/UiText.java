package io.github.wxxsfxyzm.codecinjector.core;

import java.util.Locale;

/** Texts the hooks add to other apps' pages: Chinese on a Chinese system, English otherwise. */
public final class UiText {
    private UiText() {
    }

    public static boolean chinese() {
        return Locale.getDefault().getLanguage().equals("zh");
    }

    public static String pick(String chinese, String english) {
        return chinese() ? chinese : english;
    }
}
