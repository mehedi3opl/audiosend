using Concentus.Enums;
using Concentus.Structs;
using AudioSend.Core;

namespace AudioSend.Audio;

public class OpusEncoderService : IDisposable
{
#pragma warning disable CS0618 // Using deprecated API for compatibility
    private readonly OpusEncoder _encoder;
#pragma warning restore CS0618

    private readonly byte[] _outputBuffer;
    private bool _disposed;

    public OpusEncoderService()
    {
#pragma warning disable CS0618
        _encoder = new OpusEncoder(
            AudioFormat.SampleRate,
            AudioFormat.Channels,
            OpusApplication.OPUS_APPLICATION_AUDIO
        );
#pragma warning restore CS0618

        _encoder.Bitrate = AudioFormat.OpusBitrate;
        _encoder.Complexity = 5;
        _encoder.SignalType = OpusSignal.OPUS_SIGNAL_MUSIC;
        _encoder.UseVBR = true;

        _outputBuffer = new byte[AudioFormat.MaxOpusPacketSize];
    }

    public byte[] Encode(short[] pcmSamples)
    {
        if (pcmSamples.Length != AudioFormat.FrameSamplesTotal)
        {
            throw new ArgumentException(
                $"Expected {AudioFormat.FrameSamplesTotal} samples, got {pcmSamples.Length}");
        }

#pragma warning disable CS0618
        int encodedLength = _encoder.Encode(
            pcmSamples,
            0,
            AudioFormat.FrameSize,
            _outputBuffer,
            0,
            _outputBuffer.Length
        );
#pragma warning restore CS0618

        var result = new byte[encodedLength];
        Buffer.BlockCopy(_outputBuffer, 0, result, 0, encodedLength);
        return result;
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;
    }
}
