package app.local.design;

import java.io.IOException;

/** Thrown when a file is built in a way that this app's own quick code does not know. Then Android's slower code does the work. */
public final class Unusual extends IOException {
    /** Says for the log what is unusual. */
    Unusual(String what) {
        super(what);
    }
}
