package app.local.design;

/** A quick search in the raw data of YouTube's pages. It runs for every single part of Home, so it has to be light. */
public final class Bytes {
    private Bytes() {
    }

    /** Says where "part" stands in "all" for the first time, looking from the place "from" on. -1 when it is not there. */
    public static int find(byte[] all, byte[] part, int from) {
        if (all == null || part == null || part.length == 0) return -1;
        byte first = part[0];
        int last = all.length - part.length;
        for (int at = Math.max(0, from); at <= last; at++) {
            if (all[at] != first) continue;
            int same = 1;
            while (same < part.length && all[at + same] == part[same]) same++;
            if (same == part.length) return at;
        }
        return -1;
    }
}
