package com.example.livecap;

/** Language choices supported through the device's built-in speech recognizer. */
public final class Languages {
    public static final String[] LABELS = {
            "English (UK) - en-GB",
            "English (India) - en-IN",
            "Cantonese (Hong Kong) - zh-HK",
            "English (US) - en-US",
            "Deutsch - de-DE",
            "Français - fr-FR",
            "Español - es-ES",
            "Português (BR) - pt-BR",
            "Italiano - it-IT",
            "日本語 - ja-JP",
            "한국어 - ko-KR",
            "中文 (简体) - zh-CN"
    };
    public static final String[] TAGS = {
            "en-GB", "en-IN", "zh-HK", "en-US", "de-DE", "fr-FR", "es-ES",
            "pt-BR", "it-IT", "ja-JP", "ko-KR", "zh-CN"
    };

    private Languages() {}

    public static int indexOf(String tag) {
        for (int i = 0; i < TAGS.length; i++) if (TAGS[i].equals(tag)) return i;
        return 0;
    }

    public static String tag(int index) {
        return TAGS[Math.max(0, Math.min(TAGS.length - 1, index))];
    }
}
