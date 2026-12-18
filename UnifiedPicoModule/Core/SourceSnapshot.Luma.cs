namespace UnifiedPicoModule.Core;

public sealed partial record SourceSnapshot
{
    // A nullable extension of the current native frame. Reset alongside the
    // mouth stream on disconnect, loss of face ownership or epoch change.
    public Protocol.HeadsetMouth? DeviceMouth { get; init; }
}
