namespace UnifiedPicoModule.Core;

public sealed partial record SourceSnapshot
{
    public Protocol.HeadsetMouth? DeviceMouth { get; init; }
}
