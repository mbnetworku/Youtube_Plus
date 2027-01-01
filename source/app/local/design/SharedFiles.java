package app.local.design;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.List;

/**
 * Gives a saved file to the app that the user shares it with. Android's own address of a file shows only a number in
 * the window for sharing; this one has the name, the size and the picture too. It is closed for everybody: only the app
 * that the user has chosen gets the right to read this one file, and nobody can change anything.
 */
public final class SharedFiles extends ContentProvider {
    private static final String NAME = ".local.files";
    private static final String PICTURE = "image/";

    /** The address under which a saved file is given away. It ends with the name of the file. */
    static Uri address(Context context, SavedFile file) {
        return new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(context.getPackageName() + NAME).appendPath(file.key).appendPath(file.name).build();
    }

    /** Nothing has to be prepared, so the start of the app stays as fast as it was. */
    @Override public boolean onCreate() {
        return true;
    }

    /** The saved file that an address means. */
    private SavedFile file(Uri address) throws FileNotFoundException {
        SavedFile file = SavedFiles.find(getContext(), address.getPathSegments().get(0));
        if (file == null) throw new FileNotFoundException("this file is no longer there");
        return file;
    }

    /** Tells the other app the name and the size of the file, and whether there is a picture of it. */
    @Override public Cursor query(Uri address, String[] wanted, String selection, String[] values, String order) {
        List<String> names = new ArrayList<>();
        List<Object> facts = new ArrayList<>();
        try {
            SavedFile file = file(address);
            for (String name : wanted != null ? wanted : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}) {
                Object fact = fact(file, name);
                if (fact == null) continue;
                names.add(name);
                facts.add(fact);
            }
        } catch (FileNotFoundException e) {
            return null;
        }
        MatrixCursor answer = new MatrixCursor(names.toArray(new String[0]), 1);
        answer.addRow(facts);
        return answer;
    }

    /** One fact about a file, or null when this is not something that we tell. */
    private static Object fact(SavedFile file, String name) {
        switch (name) {
            case OpenableColumns.DISPLAY_NAME:
                return file.name;
            case OpenableColumns.SIZE:
                return file.size;
            case DocumentsContract.Document.COLUMN_MIME_TYPE:
                return file.type;
            case DocumentsContract.Document.COLUMN_FLAGS:
                // Since Android 14 the window for sharing shows either the picture or the name. For a song the name says more.
                return file.isSound() && Build.VERSION.SDK_INT >= 34 ? 0 : DocumentsContract.Document.FLAG_SUPPORTS_THUMBNAIL;
            default:
                return null;
        }
    }

    /** The kind of the file, for example "video/mp4". */
    @Override public String getType(Uri address) {
        try {
            return file(address).type;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    /** Opens the file, only for reading. */
    @Override public ParcelFileDescriptor openFile(Uri address, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("this file can only be read");
        return getContext().getContentResolver().openFileDescriptor(file(address).uri, mode);
    }

    /** Opens the picture of the file when somebody asks for a picture, else the file itself. */
    @Override public AssetFileDescriptor openTypedAssetFile(Uri address, String kind, Bundle how) throws FileNotFoundException {
        if (!kind.startsWith(PICTURE)) return super.openTypedAssetFile(address, kind, how);
        SavedFile file = file(address);
        if (file.picture == null) return getContext().getContentResolver().openTypedAssetFileDescriptor(file.uri, kind, how);
        return new AssetFileDescriptor(ParcelFileDescriptor.open(file.picture, ParcelFileDescriptor.MODE_READ_ONLY), 0, AssetFileDescriptor.UNKNOWN_LENGTH);
    }

    /** Nobody can add something here. */
    @Override public Uri insert(Uri address, ContentValues values) {
        return null;
    }

    /** Nobody can change something here. */
    @Override public int update(Uri address, ContentValues values, String selection, String[] arguments) {
        return 0;
    }

    /** Nobody can delete something here. */
    @Override public int delete(Uri address, String selection, String[] arguments) {
        return 0;
    }
}
