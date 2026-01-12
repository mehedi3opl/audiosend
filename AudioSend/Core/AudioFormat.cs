namespace AudioSend.Core;

public static class AudioFormat
{
    public const int SampleRate = 48000;
    public const int Channels = 2;
    public const int BitsPerSample = 16;
    public const int BytesPerSample = BitsPerSample / 8;

    public const int FrameDurationMs = 20;
    public const int FrameSize = SampleRate * FrameDurationMs / 1000; // 960 samples per channel
    public const int FrameSamplesTotal = FrameSize * Channels; // 1920 samples total
    public const int FrameBytes = FrameSamplesTotal * BytesPerSample; // 3840 bytes

    public const int OpusBitrate = 128000;
    public const int MaxOpusPacketSize = 4000;

    public const int AudioPort = 5004;
    public const int DiscoveryPort = 5005;

    public const uint PacketMagic = 0x41554449; // "AUDI"
}
