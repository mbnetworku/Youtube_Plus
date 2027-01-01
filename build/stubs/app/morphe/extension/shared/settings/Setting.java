package app.morphe.extension.shared.settings;
/** Only for the compiler: one setting of the app. Not put into the app. */
public class Setting<T> { public final String key; public final T defaultValue; public Setting(String key, T value, boolean restart) { this.key = key; this.defaultValue = value; } public static Setting<?> getSettingFromPath(String key) { return null; } }
