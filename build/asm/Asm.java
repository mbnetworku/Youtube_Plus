import brut.androlib.mod.SmaliMod;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.writer.builder.DexBuilder;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Collectors;
/** Turns one folder of smali files into one dex file. */
public class Asm {
    /** Arguments: the smali folder, then the dex file to write. */
    public static void main(String[] args) throws Exception {
        DexBuilder dex = new DexBuilder(new Opcodes(26, -1));
        for (Path p : Files.walk(Paths.get(args[0])).filter(f -> f.toString().endsWith(".smali")).collect(Collectors.toList())) {
            if (!SmaliMod.assembleSmaliFile(p.toFile(), dex, 26)) throw new IllegalStateException("cannot assemble " + p);
        }
        dex.writeTo(new FileDataStore(new File(args[1])));
    }
}
