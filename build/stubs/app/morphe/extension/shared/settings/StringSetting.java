package app.morphe.extension.shared.settings;
/** Only for the compiler: a setting with a text. Not put into the app. */
public class StringSetting extends Setting<String> { public StringSetting(String key, String value, boolean restart) { super(key, value, restart); } }
