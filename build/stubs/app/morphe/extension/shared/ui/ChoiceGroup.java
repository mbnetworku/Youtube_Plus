package app.morphe.extension.shared.ui;
import android.content.Context; import android.view.View; import java.util.List; import java.util.function.Consumer; import java.util.function.Function;
/** Only for the compiler: a list of which one line is ticked. Not put into the app. */
public final class ChoiceGroup<T> { public static <T> ChoiceGroup<T> list(Context c, Consumer<T> picked) { return null; } public void setOptions(List<? extends T> options, Function<? super T, ? extends CharSequence> name) { } public void setSummary(T option, CharSequence text) { } public void setChecked(T option) { } public T getChecked() { return null; } public View getView() { return null; } }
