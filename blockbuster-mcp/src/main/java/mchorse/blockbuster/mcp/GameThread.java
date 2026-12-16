package mchorse.blockbuster.mcp;

import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Helpers to run work on the Minecraft server thread. */
public final class GameThread
{
    private GameThread()
    {}

    public static MinecraftServer server()
    {
        return ServerLifecycleHooks.getCurrentServer();
    }

    public static MinecraftServer requireServer()
    {
        MinecraftServer server = server();

        if (server == null)
        {
            throw new IllegalStateException("No world is loaded (no running server). Open or create a world first.");
        }

        return server;
    }

    /** Runs {@code task} on the server thread and waits for the result (max 20 s). */
    public static <T> T onServer(Callable<T> task) throws Exception
    {
        MinecraftServer server = requireServer();

        if (server.isSameThread())
        {
            return task.call();
        }

        CompletableFuture<T> future = new CompletableFuture<>();

        server.execute(() ->
        {
            try
            {
                future.complete(task.call());
            }
            catch (Throwable t)
            {
                future.completeExceptionally(t);
            }
        });

        try
        {
            return future.get(20, TimeUnit.SECONDS);
        }
        catch (java.util.concurrent.ExecutionException e)
        {
            Throwable cause = e.getCause();

            throw cause instanceof Exception ex ? ex : new RuntimeException(cause);
        }
    }
}
