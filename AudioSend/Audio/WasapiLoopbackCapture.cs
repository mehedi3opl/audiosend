using NAudio.Wave;
using AudioSend.Core;
using System.Runtime.InteropServices;

namespace AudioSend.Audio;

public class WasapiLoopbackCapture : IDisposable
{
    private readonly NAudio.Wave.WasapiLoopbackCapture? _capture;
    private readonly WaveFormat _targetFormat;
    private readonly List<byte> _buffer = new();
    private readonly object _bufferLock = new();
    private readonly bool _isWindows;
    private bool _disposed;

    public event Action<short[]>? FrameAvailable;

    public WasapiLoopbackCapture()
    {
        _isWindows = RuntimeInformation.IsOSPlatform(OSPlatform.Windows);
        _targetFormat = new WaveFormat(AudioFormat.SampleRate, AudioFormat.BitsPerSample, AudioFormat.Channels);

        if (_isWindows)
        {
            try
            {
                _capture = new NAudio.Wave.WasapiLoopbackCapture();
                _capture.DataAvailable += OnDataAvailable;
                _capture.RecordingStopped += OnRecordingStopped;
            }
            catch (Exception ex)
            {
                Console.WriteLine($"Failed to initialize WASAPI: {ex.Message}");
                _capture = null;
            }
        }
        else
        {
            Console.WriteLine("WASAPI is only available on Windows. Audio capture disabled.");
            _capture = null;
        }
    }

    public WaveFormat? CaptureFormat => _capture?.WaveFormat;
    public WaveFormat TargetFormat => _targetFormat;
    public bool IsAvailable => _capture != null;

    private void OnDataAvailable(object? sender, WaveInEventArgs e)
    {
        if (e.BytesRecorded == 0) return;

        // Convert captured audio to target format
        byte[] converted = ConvertToTargetFormat(e.Buffer, e.BytesRecorded);

        lock (_bufferLock)
        {
            _buffer.AddRange(converted);

            // Process complete frames
            while (_buffer.Count >= AudioFormat.FrameBytes)
            {
                var frameData = _buffer.Take(AudioFormat.FrameBytes).ToArray();
                _buffer.RemoveRange(0, AudioFormat.FrameBytes);

                // Convert bytes to shorts
                var samples = new short[AudioFormat.FrameSamplesTotal];
                Buffer.BlockCopy(frameData, 0, samples, 0, AudioFormat.FrameBytes);

                FrameAvailable?.Invoke(samples);
            }
        }
    }

    private byte[] ConvertToTargetFormat(byte[] sourceData, int bytesRecorded)
    {
        if (_capture == null) return Array.Empty<byte>();

        var sourceFormat = _capture.WaveFormat;

        // If source is float, convert to PCM16
        if (sourceFormat.Encoding == WaveFormatEncoding.IeeeFloat)
        {
            return ConvertFloatToPcm16(sourceData, bytesRecorded, sourceFormat);
        }

        // If formats already match, return as is
        if (sourceFormat.SampleRate == _targetFormat.SampleRate &&
            sourceFormat.BitsPerSample == _targetFormat.BitsPerSample &&
            sourceFormat.Channels == _targetFormat.Channels)
        {
            var result = new byte[bytesRecorded];
            Buffer.BlockCopy(sourceData, 0, result, 0, bytesRecorded);
            return result;
        }

        // Simple conversion for different sample rates (basic resampling)
        return ConvertFloatToPcm16(sourceData, bytesRecorded, sourceFormat);
    }

    private byte[] ConvertFloatToPcm16(byte[] sourceData, int bytesRecorded, WaveFormat sourceFormat)
    {
        int floatSamples = bytesRecorded / 4; // 4 bytes per float
        var pcmData = new byte[floatSamples * 2]; // 2 bytes per PCM16 sample

        for (int i = 0; i < floatSamples; i++)
        {
            float sample = BitConverter.ToSingle(sourceData, i * 4);
            // Clamp and convert to short
            sample = Math.Max(-1f, Math.Min(1f, sample));
            short pcmSample = (short)(sample * 32767);
            pcmData[i * 2] = (byte)(pcmSample & 0xFF);
            pcmData[i * 2 + 1] = (byte)((pcmSample >> 8) & 0xFF);
        }

        return pcmData;
    }

    private void OnRecordingStopped(object? sender, StoppedEventArgs e)
    {
        if (e.Exception != null)
        {
            Console.WriteLine($"Recording stopped with error: {e.Exception.Message}");
        }
    }

    public void Start()
    {
        if (_capture == null)
        {
            Console.WriteLine("Audio capture not available on this platform.");
            return;
        }

        Console.WriteLine($"Starting capture: {_capture.WaveFormat}");
        Console.WriteLine($"Target format: {_targetFormat}");
        _capture.StartRecording();
    }

    public void Stop()
    {
        _capture?.StopRecording();
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;

        if (_capture != null)
        {
            _capture.DataAvailable -= OnDataAvailable;
            _capture.RecordingStopped -= OnRecordingStopped;
            _capture.Dispose();
        }
    }
}
