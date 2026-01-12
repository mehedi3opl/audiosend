using Microsoft.Extensions.Hosting;
using AudioSend.Audio;
using AudioSend.Network;

namespace AudioSend.Services;

public class AudioStreamingHostedService : IHostedService, IDisposable
{
    private readonly WasapiLoopbackCapture _capture;
    private readonly OpusEncoderService _encoder;
    private readonly UdpStreamingService _streamer;
    private readonly DiscoveryService _discovery;
    private readonly CancellationTokenSource _cts = new();

    private long _packetsSent;
    private long _bytesSent;
    private DateTime _startTime;
    private Timer? _statsTimer;

    public AudioStreamingHostedService()
    {
        _capture = new WasapiLoopbackCapture();
        _encoder = new OpusEncoderService();
        _streamer = new UdpStreamingService();
        _discovery = new DiscoveryService();

        _capture.FrameAvailable += OnFrameAvailable;
    }

    public Task StartAsync(CancellationToken cancellationToken)
    {
        Console.WriteLine("=== AudioSend Server ===");
        Console.WriteLine();

        _startTime = DateTime.UtcNow;

        // Start discovery service
        _discovery.Start();

        // Start streaming service
        _streamer.Start();

        // Start audio capture (only works on Windows)
        if (_capture.IsAvailable)
        {
            _capture.Start();
        }
        else
        {
            Console.WriteLine("WARNING: Audio capture not available.");
            Console.WriteLine("This server requires Windows for WASAPI audio capture.");
        }

        Console.WriteLine();
        Console.WriteLine("Server is running. Press Ctrl+C to stop.");
        Console.WriteLine();

        // Start stats logging
        _statsTimer = new Timer(LogStats, null, TimeSpan.FromSeconds(5), TimeSpan.FromSeconds(5));

        return Task.CompletedTask;
    }

    private async void OnFrameAvailable(short[] samples)
    {
        try
        {
            // Encode to Opus
            var opusData = _encoder.Encode(samples);

            // Stream to clients
            await _streamer.SendAudioAsync(opusData);

            _packetsSent++;
            _bytesSent += opusData.Length;
        }
        catch (Exception ex)
        {
            Console.WriteLine($"Error processing frame: {ex.Message}");
        }
    }

    private void LogStats(object? state)
    {
        var elapsed = DateTime.UtcNow - _startTime;
        var bitrateKbps = _bytesSent * 8.0 / elapsed.TotalSeconds / 1000;

        Console.WriteLine($"[Stats] Clients: {_streamer.ConnectedClients} | " +
                          $"Packets: {_packetsSent:N0} | " +
                          $"Bitrate: {bitrateKbps:F1} kbps | " +
                          $"Uptime: {elapsed:hh\\:mm\\:ss}");
    }

    public Task StopAsync(CancellationToken cancellationToken)
    {
        Console.WriteLine();
        Console.WriteLine("Stopping server...");

        _capture.Stop();
        _statsTimer?.Dispose();

        return Task.CompletedTask;
    }

    public void Dispose()
    {
        _cts.Cancel();
        _capture.FrameAvailable -= OnFrameAvailable;
        _capture.Dispose();
        _encoder.Dispose();
        _streamer.Dispose();
        _discovery.Dispose();
        _cts.Dispose();
    }
}
