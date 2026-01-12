using System.Buffers.Binary;

namespace AudioSend.Core;

public readonly struct AudioPacket
{
    public uint Magic { get; init; }
    public uint SequenceNumber { get; init; }
    public long Timestamp { get; init; }
    public ushort PayloadLength { get; init; }
    public byte[] OpusData { get; init; }

    public const int HeaderSize = 18; // 4 + 4 + 8 + 2 bytes

    public byte[] ToBytes()
    {
        var buffer = new byte[HeaderSize + OpusData.Length];
        var span = buffer.AsSpan();

        BinaryPrimitives.WriteUInt32BigEndian(span[..4], Magic);
        BinaryPrimitives.WriteUInt32BigEndian(span[4..8], SequenceNumber);
        BinaryPrimitives.WriteInt64BigEndian(span[8..16], Timestamp);
        BinaryPrimitives.WriteUInt16BigEndian(span[16..18], (ushort)OpusData.Length);
        OpusData.CopyTo(span[18..]);

        return buffer;
    }

    public static AudioPacket FromBytes(ReadOnlySpan<byte> data)
    {
        if (data.Length < HeaderSize)
            throw new ArgumentException("Data too short for audio packet");

        var magic = BinaryPrimitives.ReadUInt32BigEndian(data[..4]);
        var sequenceNumber = BinaryPrimitives.ReadUInt32BigEndian(data[4..8]);
        var timestamp = BinaryPrimitives.ReadInt64BigEndian(data[8..16]);
        var payloadLength = BinaryPrimitives.ReadUInt16BigEndian(data[16..18]);

        if (data.Length < HeaderSize + payloadLength)
            throw new ArgumentException("Data too short for payload");

        var opusData = data.Slice(18, payloadLength).ToArray();

        return new AudioPacket
        {
            Magic = magic,
            SequenceNumber = sequenceNumber,
            Timestamp = timestamp,
            PayloadLength = payloadLength,
            OpusData = opusData
        };
    }

    public static AudioPacket Create(uint sequenceNumber, byte[] opusData)
    {
        return new AudioPacket
        {
            Magic = AudioFormat.PacketMagic,
            SequenceNumber = sequenceNumber,
            Timestamp = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() * 1000, // microseconds
            PayloadLength = (ushort)opusData.Length,
            OpusData = opusData
        };
    }

    public bool IsValid => Magic == AudioFormat.PacketMagic;
}
