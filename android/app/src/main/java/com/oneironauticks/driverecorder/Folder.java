package com.oneironauticks.driverecorder;

import android.content.Context;
import android.os.Environment;
import android.os.IBinder;
import android.util.Log;

import java.io.File;

/** The app's own folders on the shared storage of the car: for records, photos and GPX files. Android's getExternalFilesDir would also make them on every USB drive that is plugged in, and the app writes nothing there. */
final class Folder {
    private Folder() { }

    /** Android/data/<app>/files/<kind>. It is made if it is not there yet. null if that does not work */
    static File of(Context c, String kind) {
        File dir = new File(Environment.getExternalStorageDirectory(), "Android/data/" + c.getPackageName() + "/files/" + kind);
        if (dir.isDirectory() || dir.mkdirs()) return dir;
        // After a new installation nothing of the app is there, and it may not make its first folder itself. This service does it for apps, one folder at a time
        try {
            Object disks = Class.forName("android.os.storage.IMountService$Stub").getMethod("asInterface", IBinder.class).invoke(null, Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "mount"));
            Class.forName("android.os.storage.IMountService").getMethod("mkdirs", String.class, String.class).invoke(disks, c.getPackageName(), dir.getPath());
        } catch (Exception e) { Log.w("Recorder", "folder not made: " + e); }
        return dir.isDirectory() ? dir : c.getExternalFilesDir(kind);
    }
}
