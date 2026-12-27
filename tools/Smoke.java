import id.veltrix.app.core.NativeCore;
import java.util.Arrays;

public class Smoke {
  static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

  public static void main(String[] args) throws Exception {
    System.load(args[0]);
    NativeCore n = new NativeCore();
    check(n.hidDescriptor().length > 100, "descriptor");
    check(n.keyboardReport(1, new int[] {4, 5}).length == 8, "keyboard");
    check(n.mouseReport(1, 500, 0, 0, 0)[1] == 127, "mouse");
    check(n.consumerReport(0xCD)[0] == (byte) 0xCD, "consumer");
    check(Arrays.equals(n.textToHid("aé"), new int[] {4, -1}), "text");
    byte[] frame = n.encodeFrame(23, 7, new byte[] {1, 0, 0, 0, 0, 0, 0, 0, 0});
    long decoder = n.decoderNew(131072);
    byte[][] out = n.decoderPush(decoder, Arrays.copyOf(frame, 100), frame.length);
    check(out.length == 1 && out[0][1] == 23, "decode");
    for (int i = 0; i < 20000; i++) check(n.decoderPush(decoder, frame, frame.length).length == 1, "loop");
    try { n.decoderPush(decoder, new byte[] {0, 0, 0, 6, 9, 7, 0, 0, 0, 0}, 10); check(false, "bad version"); }
    catch (IllegalArgumentException expected) {}
    n.decoderFree(decoder);
    try { n.decoderPush(decoder, frame, frame.length); check(false, "freed handle"); }
    catch (IllegalArgumentException expected) {}
    long queue = n.queueNew(100);
    check(n.queuePush(queue, 4, frame), "push");
    check(n.queuePush(queue, 0, new byte[] {9}), "push priority");
    check(n.queuePop(queue, 10)[0] == 9, "priority order");
    n.queuePop(queue, 10);
    check(n.queuePop(queue, 10) == null, "empty");
    for (int i = 0; i < 3; i++) check(n.queuePush(queue, 3, frame), "video");
    check(!n.queuePush(queue, 3, frame), "video lane bounded");
    for (int i = 0; i < 3; i++) n.queuePop(queue, 10);
    Thread waiter = new Thread(() -> n.queuePop(queue, 30000));
    waiter.start();
    Thread.sleep(100);
    n.queueClose(queue);
    waiter.join(2000);
    check(!waiter.isAlive(), "close wakes");
    n.queueFree(queue);
    long hash = n.hashNew();
    n.hashUpdate(hash, "abc".getBytes(), 0, 3);
    check((n.hashFinish(hash)[0] & 255) == 0xba, "sha256");
    byte[] zero = new byte[32];
    check(n.pairingCode(zero, zero, zero, zero).matches("\\d{6}"), "pairing code");
    check(n.mapPoint(50, 100, 100, 200, 10, 10)[1] == 0.5f, "map");
    check(n.mapPoint(0, 0, 100, 200, 10, 10) == null, "map outside");
    System.out.println("JNI smoke OK");
  }
}
