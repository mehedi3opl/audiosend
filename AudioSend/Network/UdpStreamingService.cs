using System.Collections.Concurrent;
using System.Net;
using System.Net.Sockets;
using AudioSend.Core;

namespace AudioSend.Network;

public class UdpStreamingService : IDisposable
{
    private readonly UdpClient? _udpClient;
    private readonly ConcurrentDictionary<string, ClientInfo> _clients = new();
    private readonly CancellationTokenSource _cts = new();
    private readonly int _port;
    private uint _sequenceNumber;
    private bool _disposed;
    private Task? _receiveTask;

    public int ConnectedClients => _clients.Count;
    public bool IsAvailable => _udpClient != null;

    public UdpStreamingService(int port = AudioFormat.AudioPort)
    {
        _port = port;
        try
        {
            _udpClient = new UdpClient();
            _udpClient.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
            _udpClient.Client.Bind(new IPEndPoint(IPAddress.Any, port));
            _udpClient.EnableBroadcast = true;
        }
        catch (SocketException ex)
        {
            Console.WriteLine($"ERROR: Could not bind to port {port}: {ex.Message}");
            Console.WriteLine("Another instance may be running. Kill it or use a different port.");
            _udpClient = null;
        }
    }

    public void Start()
    {
        if (_udpClient == null)
        {
            Console.WriteLine("UDP Streaming service not available (port binding failed)");
            return;
        }
        _receiveTask = ReceiveClientMessagesAsync(_cts.Token);
        Console.WriteLine($"UDP Streaming started on port {_port}");
    }

    private async Task ReceiveClientMessagesAsync(CancellationToken ct)
    {
        if (_udpClient == null) return;

        while (!ct.IsCancellationRequested)
        {
            try
            {
                var result = await _udpClient.ReceiveAsync(ct);
                var message = System.Text.Encoding.UTF8.GetString(result.Buffer);

                if (message.Contains("subscribe"))
                {
                    var clientKey = result.RemoteEndPoint.ToString();
                    _clients[clientKey] = new ClientInfo
                    {
                        EndPoint = result.RemoteEndPoint,
                        LastSeen = DateTime.UtcNow
                    };
                    Console.WriteLine($"Client subscribed: {clientKey}");
                }
                else if (message.Contains("unsubscribe"))
                {
                    var clientKey = result.RemoteEndPoint.ToString();
                    _clients.TryRemove(clientKey, out _);
                    Console.WriteLine($"Client unsubscribed: {clientKey}");
                }
                else if (message.Contains("heartbeat"))
                {
                    var clientKey = result.RemoteEndPoint.ToString();
                    if (_clients.TryGetValue(clientKey, out var info))
                    {
                        info.LastSeen = DateTime.UtcNow;
                    }
                }
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch (Exception ex)
            {
                Console.WriteLine($"Error receiving: {ex.Message}");
            }
        }
    }

    public async Task SendAudioAsync(byte[] opusData)
    {
        if (_udpClient == null || _clients.IsEmpty) return;

        var packet = AudioPacket.Create(_sequenceNumber++, opusData);
        var data = packet.ToBytes();

        // Remove stale clients (no heartbeat for 10 seconds)
        var staleThreshold = DateTime.UtcNow.AddSeconds(-10);
        foreach (var kvp in _clients)
        {
            if (kvp.Value.LastSeen < staleThreshold)
            {
                _clients.TryRemove(kvp.Key, out _);
                Console.WriteLine($"Removed stale client: {kvp.Key}");
            }
        }

        // Send to all active clients
        var tasks = _clients.Values.Select(client =>
            _udpClient.SendAsync(data, data.Length, client.EndPoint));

        await Task.WhenAll(tasks);
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;

        _cts.Cancel();
        _receiveTask?.Wait(1000);
        _udpClient?.Dispose();
        _cts.Dispose();
    }

    private class ClientInfo
    {
        public required IPEndPoint EndPoint { get; init; }
        public DateTime LastSeen { get; set; }
    }
}
