package com.oneironauticks.driverecorder;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

/**
 * Whether the stock valet mode is on. While it is on, the app shows neither the position nor the records.
 *
 * <p>Reads the single column valet_mode of ValetModeDB (1 = on), as the stock apps do. No other column is ever asked for.
 * If it cannot be read (unknown), it counts as off. 1 = on is an assumption that has not been confirmed in the car yet.
 */
final class Privacy {

    static final Uri VALET = Uri.parse("content://com.hkmc.telematics.service.valetmode.db.ValetModeDB/valet");

    private Privacy() { }

    /** Reads only the valet_mode column of ValetModeDB. Counts as off if it cannot be read. */
    static boolean valet(Context ctx) {
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(VALET, new String[] {"valet_mode"}, null, null, null);   // ONLY this column
            if (c != null && c.moveToFirst()) return c.getInt(0) == 1;
        } catch (Throwable t) {
            Log.w("Privacy", "valet not readable", t);
        } finally {
            if (c != null) c.close();
        }
        return false;
    }
}
