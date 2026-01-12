using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text.Json;
using AudioSend.Core;

namespace AudioSend.Network;

public class DiscoveryService : IDisposable
{
    private readonly UdpClient? _udpClient;
    private readonly CancellationTokenSource _cts = new();
    private readonly string _serverName;
    private readonly int _audioPort;
    private bool _disposed;
    private Task? _listenTask;

    public bool IsAvailable => _udpClient != null;

    public DiscoveryService(string serverName = "AudioSend-Server", int audioPort = AudioFormat.AudioPort)
    {
        _serverName = serverName;
        _audioPort = audioPort;
        try
        {
            _udpClient = new UdpClient();
            _udpClient.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
            _udpClient.Client.Bind(new IPEndPoint(IPAddress.Any, AudioFormat.DiscoveryPort));
            _udpClient.EnableBroadcast = true;
        }
        catch (SocketException ex)
        {
            Console.WriteLine($"ERROR: Could not bind discovery port {AudioFormat.DiscoveryPort}: {ex.Message}");
            _udpClient = null;
        }
    }

    public void Start()
    {
        if (_udpClient == null)
        {
            Console.WriteLine("Discovery service not available (port binding failed)");
            return;
        }
        _listenTask = ListenForDiscoveryAsync(_cts.Token);
        Console.WriteLine($"Discovery service started on port {AudioFormat.DiscoveryPort}");
    }

    private async Task ListenForDiscoveryAsync(CancellationToken ct)
    {
        if (_udpClient == null) return;

        while (!ct.IsCancellationRequested)
        {
            try
            {
                var result = await _udpClient.ReceiveAsync(ct);
                var message = System.Text.Encoding.UTF8.GetString(result.Buffer);

                if (message.Contains("discovery_request"))
                {
                    Console.WriteLine($"Discovery request from: {result.RemoteEndPoint}");
                    await SendDiscoveryResponseAsync(result.RemoteEndPoint);
                }
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch (Exception ex)
            {
                Console.WriteLine($"Discovery error: {ex.Message}");
            }
        }
    }

    private async Task SendDiscoveryResponseAsync(IPEndPoint clientEndpoint)
    {
        var localIp = GetLocalIPAddress();

        var response = new DiscoveryResponse
        {
            Type = "discovery_response",
            ServerName = _serverName,
            ServerIp = localIp,
            AudioPort = _audioPort,
            SampleRate = AudioFormat.SampleRate,
            Channels = AudioFormat.Channels,
            OpusBitrate = AudioFormat.OpusBitrate
        };

        var json = JsonSerializer.Serialize(response);
        var data = System.Text.Encoding.UTF8.GetBytes(json);

        if (_udpClient != null)
            await _udpClient.SendAsync(data, data.Length, clientEndpoint);
        Console.WriteLine($"Sent discovery response to {clientEndpoint}");
    }

    private static string GetLocalIPAddress()
    {
        // Get the first non-loopback IPv4 address
        foreach (var networkInterface in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (networkInterface.OperationalStatus != OperationalStatus.Up)
                continue;

            if (networkInterface.NetworkInterfaceType == NetworkInterfaceType.Loopback)
                continue;

            var properties = networkInterface.GetIPProperties();
            foreach (var address in properties.UnicastAddresses)
            {
                if (address.Address.AddressFamily == AddressFamily.InterNetwork)
                {
                    return address.Address.ToString();
                }
            }
        }

        return "127.0.0.1";
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;

        _cts.Cancel();
        _listenTask?.Wait(1000);
        _udpClient?.Dispose();
        _cts.Dispose();
    }

    private record DiscoveryResponse
    {
        public required string Type { get; init; }
        public required string ServerName { get; init; }
        public required string ServerIp { get; init; }
        public required int AudioPort { get; init; }
        public required int SampleRate { get; init; }
        public required int Channels { get; init; }
        public required int OpusBitrate { get; init; }
    }
}
