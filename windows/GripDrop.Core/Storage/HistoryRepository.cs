namespace GripDrop.Core.Storage;

using GripDrop.Core.Models;
using Microsoft.Data.Sqlite;

/// <summary>
/// Local-only SQLite persistence matching Android Room TransferEntity schema:
/// transfers(id, dir, peer, name, mime, size, sha256, status, pct, ts, path)
/// Stored under %LocalAppData%\GripDrop\gripdrop.db (no admin rights required).
/// </summary>
public sealed class HistoryRepository
{
    private readonly string _connectionString;

    public HistoryRepository(string? dbPath = null)
    {
        string path = dbPath ?? Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "GripDrop", "gripdrop.db");

        string? dir = Path.GetDirectoryName(path);
        if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);

        _connectionString = $"Data Source={path}";
        InitializeSchema();
    }

    private void InitializeSchema()
    {
        using var conn = new SqliteConnection(_connectionString);
        conn.Open();
        using var cmd = conn.CreateCommand();
        cmd.CommandText = """
            CREATE TABLE IF NOT EXISTS transfers (
                id TEXT PRIMARY KEY NOT NULL,
                dir TEXT NOT NULL,
                peer TEXT NOT NULL,
                name TEXT NOT NULL,
                mime TEXT NOT NULL,
                size INTEGER NOT NULL,
                sha256 TEXT NOT NULL,
                status TEXT NOT NULL,
                pct REAL NOT NULL,
                ts INTEGER NOT NULL,
                path TEXT NOT NULL
            );
            """;
        cmd.ExecuteNonQuery();
    }

    public async Task UpsertAsync(TransferRecord record)
    {
        await using var conn = new SqliteConnection(_connectionString);
        await conn.OpenAsync().ConfigureAwait(false);
        await using var cmd = conn.CreateCommand();
        cmd.CommandText = """
            INSERT OR REPLACE INTO transfers (id, dir, peer, name, mime, size, sha256, status, pct, ts, path)
            VALUES ($id, $dir, $peer, $name, $mime, $size, $sha256, $status, $pct, $ts, $path);
            """;
        cmd.Parameters.AddWithValue("$id", record.Id);
        cmd.Parameters.AddWithValue("$dir", record.Dir);
        cmd.Parameters.AddWithValue("$peer", record.Peer);
        cmd.Parameters.AddWithValue("$name", record.Name);
        cmd.Parameters.AddWithValue("$mime", record.Mime);
        cmd.Parameters.AddWithValue("$size", record.Size);
        cmd.Parameters.AddWithValue("$sha256", record.Sha256);
        cmd.Parameters.AddWithValue("$status", record.Status);
        cmd.Parameters.AddWithValue("$pct", record.Pct);
        cmd.Parameters.AddWithValue("$ts", record.Ts);
        cmd.Parameters.AddWithValue("$path", record.Path);
        await cmd.ExecuteNonQueryAsync().ConfigureAwait(false);
    }

    public async Task<TransferRecord?> GetByIdAsync(string id)
    {
        await using var conn = new SqliteConnection(_connectionString);
        await conn.OpenAsync().ConfigureAwait(false);
        await using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, dir, peer, name, mime, size, sha256, status, pct, ts, path FROM transfers WHERE id = $id LIMIT 1;";
        cmd.Parameters.AddWithValue("$id", id);

        await using var reader = await cmd.ExecuteReaderAsync().ConfigureAwait(false);
        if (!await reader.ReadAsync().ConfigureAwait(false)) return null;
        return ReadRecord(reader);
    }

    public async Task<List<TransferRecord>> GetAllAsync()
    {
        var list = new List<TransferRecord>();
        await using var conn = new SqliteConnection(_connectionString);
        await conn.OpenAsync().ConfigureAwait(false);
        await using var cmd = conn.CreateCommand();
        cmd.CommandText = "SELECT id, dir, peer, name, mime, size, sha256, status, pct, ts, path FROM transfers ORDER BY ts DESC;";

        await using var reader = await cmd.ExecuteReaderAsync().ConfigureAwait(false);
        while (await reader.ReadAsync().ConfigureAwait(false))
        {
            list.Add(ReadRecord(reader));
        }
        return list;
    }

    public async Task DeleteAsync(string id)
    {
        await using var conn = new SqliteConnection(_connectionString);
        await conn.OpenAsync().ConfigureAwait(false);
        await using var cmd = conn.CreateCommand();
        cmd.CommandText = "DELETE FROM transfers WHERE id = $id;";
        cmd.Parameters.AddWithValue("$id", id);
        await cmd.ExecuteNonQueryAsync().ConfigureAwait(false);
    }

    private static TransferRecord ReadRecord(SqliteDataReader r) => new()
    {
        Id = r.GetString(0),
        Dir = r.GetString(1),
        Peer = r.GetString(2),
        Name = r.GetString(3),
        Mime = r.GetString(4),
        Size = r.GetInt64(5),
        Sha256 = r.GetString(6),
        Status = r.GetString(7),
        Pct = r.GetDouble(8),
        Ts = r.GetInt64(9),
        Path = r.GetString(10)
    };
}
