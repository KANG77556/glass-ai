package android.companion.virtual;
public final class VirtualDevice {
    public int getDeviceId() { throw new RuntimeException(); }
    public String getName() { throw new RuntimeException(); }
    public boolean hasCustomCameraSupport() { throw new RuntimeException(); }
}
