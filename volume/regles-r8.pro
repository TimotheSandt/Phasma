# Lancés par leur nom de classe dans le processus du compte shell.
-keep class com.phasma.volume.shell.ServiceShizuku { *; }
-keep class com.phasma.volume.shell.Main { *; }
# Appelée par réflexion (secours sans UserService).
-keepclassmembers class rikka.shizuku.Shizuku { *** newProcess(...); }
# Classes cachées d'Android, absentes du SDK : leurs méthodes redéfinies gardent leur nom.
-dontwarn android.media.AudioFocusInfo
-dontwarn android.media.audiopolicy.**
-keep class com.phasma.volume.shell.ArbitreFocus$* { *; }
