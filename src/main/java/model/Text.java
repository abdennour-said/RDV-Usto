package model;

import java.util.function.UnaryOperator;

/**
 * Lets the model show its labels ("Confirmé", "Acceptée"...) in the interface language without
 * depending on the interface: the interface installs its translator here (see ui.common.I18n).
 */
public final class Text {
    private Text() {}

    private static UnaryOperator<String> translator = s -> s;

    public static void setTranslator(UnaryOperator<String> t) { translator = t == null ? s -> s : t; }

    public static String translate(String french) { return translator.apply(french); }
}
