package mchorse.blockbuster.mcp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Minimal MCP "Streamable HTTP" transport (POST /mcp, JSON responses) on a plain ServerSocket,
 * so no JDK HTTP-server module is needed inside the game's module layer.
 */
public final class McpHttpServer implements AutoCloseable
{
    private static final Logger LOGGER = LoggerFactory.getLogger("blockbuster_mcp");
    private static final int MAX_BODY = 8 * 1024 * 1024;

    private final McpProtocol protocol;
    private final String bind;
    private final int port;
    private final String token;
    private final boolean loopback;

    private ServerSocket socket;
    private ExecutorService pool;
    private volatile boolean running;

    public McpHttpServer(McpProtocol protocol, String bind, int port, String token)
    {
        this.protocol = protocol;
        this.bind = bind;
        this.port = port;
        this.token = token == null ? "" : token;

        boolean loop;

        try
        {
            loop = InetAddress.getByName(bind).isLoopbackAddress();
        }
        catch (IOException e)
        {
            loop = false;
        }

        this.loopback = loop;
    }

    public void start() throws IOException
    {
        this.socket = new ServerSocket();
        this.socket.setReuseAddress(true);
        this.socket.bind(new InetSocketAddress(InetAddress.getByName(this.bind), this.port), 32);

        AtomicInteger counter = new AtomicInteger();
        ThreadFactory factory = runnable ->
        {
            Thread thread = new Thread(runnable, "MCP-Http-" + counter.incrementAndGet());

            thread.setDaemon(true);

            return thread;
        };

        this.pool = Executors.newCachedThreadPool(factory);
        this.running = true;

        Thread acceptor = new Thread(this::acceptLoop, "MCP-Acceptor");

        acceptor.setDaemon(true);
        acceptor.start();

        LOGGER.info("MCP server listening on http://{}:{}/mcp{}", this.bind, this.port, this.token.isEmpty() ? "" : " (bearer token required)");
    }

    private void acceptLoop()
    {
        while (this.running)
        {
            try
            {
                Socket client = this.socket.accept();

                this.pool.execute(() -> this.serve(client));
            }
            catch (IOException e)
            {
                if (this.running)
                {
                    LOGGER.warn("MCP accept failed", e);
                }
            }
        }
    }

    private void serve(Socket client)
    {
        try (client)
        {
            client.setSoTimeout(60_000);

            InputStream in = new java.io.BufferedInputStream(client.getInputStream());
            OutputStream out = client.getOutputStream();

            String requestLine = readLine(in);

            if (requestLine == null || requestLine.isEmpty())
            {
                return;
            }

            String[] parts = requestLine.split(" ");

            if (parts.length < 2)
            {
                respond(out, 400, "Bad Request", null, "text/plain", "bad request");

                return;
            }

            String method = parts[0].toUpperCase(Locale.ROOT);
            String path = parts[1].split("\\?")[0];
            Map<String, String> headers = new HashMap<>();
            String line;

            while ((line = readLine(in)) != null && !line.isEmpty())
            {
                int colon = line.indexOf(':');

                if (colon > 0)
                {
                    headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
                }
            }

            if (!this.authorized(headers))
            {
                respond(out, 403, "Forbidden", null, "text/plain", "forbidden");

                return;
            }

            if (!path.equals("/mcp") && !path.equals("/"))
            {
                respond(out, 404, "Not Found", null, "text/plain", "not found");

                return;
            }

            if (method.equals("OPTIONS"))
            {
                respond(out, 204, "No Content", null, "text/plain", "");

                return;
            }

            if (!method.equals("POST"))
            {
                respond(out, 405, "Method Not Allowed", Map.of("Allow", "POST"), "text/plain", "this MCP endpoint only supports POST");

                return;
            }

            if ("100-continue".equalsIgnoreCase(headers.get("expect")))
            {
                out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                out.flush();
            }

            byte[] body = readBody(in, headers);

            if (body == null)
            {
                respond(out, 413, "Payload Too Large", null, "text/plain", "body too large");

                return;
            }

            String text = new String(body, StandardCharsets.UTF_8);
            String response = this.protocol.handle(text);
            Map<String, String> extra = new HashMap<>();

            if (text.contains("\"initialize\""))
            {
                extra.put("Mcp-Session-Id", UUID.randomUUID().toString());
            }

            if (response == null)
            {
                respond(out, 202, "Accepted", extra, "text/plain", "");
            }
            else
            {
                respond(out, 200, "OK", extra, "application/json; charset=utf-8", response);
            }
        }
        catch (IOException ignored)
        {
            /* client went away / timed out */
        }
        catch (Throwable t)
        {
            LOGGER.warn("MCP connection failed", t);
        }
    }

    private boolean authorized(Map<String, String> headers)
    {
        /* DNS-rebinding protection: only accept local Host/Origin when bound to loopback */
        if (this.loopback)
        {
            String host = headers.get("host");

            if (host != null && !isLocalHost(stripPort(host)))
            {
                return false;
            }

            String origin = headers.get("origin");

            if (origin != null)
            {
                String o = origin.replaceFirst("^[a-zA-Z]+://", "");

                if (!isLocalHost(stripPort(o)))
                {
                    return false;
                }
            }
        }

        if (!this.token.isEmpty())
        {
            String auth = headers.get("authorization");

            return auth != null && auth.equals("Bearer " + this.token);
        }

        return true;
    }

    private static String stripPort(String hostPort)
    {
        if (hostPort.startsWith("["))
        {
            int end = hostPort.indexOf(']');

            return end > 0 ? hostPort.substring(1, end) : hostPort;
        }

        int colon = hostPort.lastIndexOf(':');

        return colon > 0 && hostPort.indexOf(':') == colon ? hostPort.substring(0, colon) : hostPort;
    }

    private static boolean isLocalHost(String host)
    {
        String h = host.toLowerCase(Locale.ROOT);

        return h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1") || h.equals("0:0:0:0:0:0:0:1");
    }

    private static byte[] readBody(InputStream in, Map<String, String> headers) throws IOException
    {
        String te = headers.get("transfer-encoding");

        if (te != null && te.toLowerCase(Locale.ROOT).contains("chunked"))
        {
            ByteArrayOutputStream body = new ByteArrayOutputStream();

            while (true)
            {
                String sizeLine = readLine(in);

                if (sizeLine == null)
                {
                    throw new IOException("unexpected end of chunked body");
                }

                int size = Integer.parseInt(sizeLine.split(";")[0].trim(), 16);

                if (size == 0)
                {
                    while (true)
                    {
                        String trailer = readLine(in);

                        if (trailer == null || trailer.isEmpty())
                        {
                            break;
                        }
                    }

                    return body.toByteArray();
                }

                if (body.size() + size > MAX_BODY)
                {
                    return null;
                }

                body.write(in.readNBytes(size));
                readLine(in);
            }
        }

        String length = headers.get("content-length");
        int size = length == null ? 0 : Integer.parseInt(length.trim());

        if (size > MAX_BODY)
        {
            return null;
        }

        return in.readNBytes(size);
    }

    private static String readLine(InputStream in) throws IOException
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int c;

        while ((c = in.read()) != -1)
        {
            if (c == '\n')
            {
                break;
            }

            if (c != '\r')
            {
                bytes.write(c);
            }
        }

        if (c == -1 && bytes.size() == 0)
        {
            return null;
        }

        return bytes.toString(StandardCharsets.ISO_8859_1);
    }

    private static void respond(OutputStream out, int status, String reason, Map<String, String> headers, String contentType, String body) throws IOException
    {
        byte[] data = body.getBytes(StandardCharsets.UTF_8);
        StringBuilder head = new StringBuilder();

        head.append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n");

        if (status != 204 && status != 202)
        {
            head.append("Content-Type: ").append(contentType).append("\r\n");
        }

        head.append("Content-Length: ").append(data.length).append("\r\n");
        head.append("Connection: close\r\n");

        if (headers != null)
        {
            headers.forEach((k, v) -> head.append(k).append(": ").append(v).append("\r\n"));
        }

        head.append("\r\n");

        out.write(head.toString().getBytes(StandardCharsets.ISO_8859_1));
        out.write(data);
        out.flush();
    }

    @Override
    public void close()
    {
        this.running = false;

        try
        {
            if (this.socket != null)
            {
                this.socket.close();
            }
        }
        catch (IOException ignored)
        {}

        if (this.pool != null)
        {
            this.pool.shutdownNow();
        }
    }
}
