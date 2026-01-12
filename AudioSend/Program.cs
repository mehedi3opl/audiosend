using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Hosting;
using AudioSend.Services;
using System.Runtime.InteropServices;

if (RuntimeInformation.IsOSPlatform(OSPlatform.Windows))
{
    Console.Title = "AudioSend - PC Audio Streaming Server";
}

var host = Host.CreateDefaultBuilder(args)
    .ConfigureServices(services =>
    {
        services.AddHostedService<AudioStreamingHostedService>();
    })
    .Build();

await host.RunAsync();
