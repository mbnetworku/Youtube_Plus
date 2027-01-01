package app.morphe.extension.shared.spoof;
/** Only for the compiler: the pass from MicroG and whether it is used. Not put into the app. */
public class MicroGStreamSpoofingPatch { public static volatile byte[] currentToken; public static boolean useMicroGSpoofing() { return false; } }
