# DuoSpace uses no reflection-based serialization; default Android/Compose rules suffice.

# ShellFs calls the hidden Shizuku.newProcess by reflection; keep it and the process class it returns.
-keepclassmembers class rikka.shizuku.Shizuku {
    private static rikka.shizuku.ShizukuRemoteProcess newProcess(java.lang.String[], java.lang.String[], java.lang.String);
}
-keep class rikka.shizuku.ShizukuRemoteProcess { *; }
