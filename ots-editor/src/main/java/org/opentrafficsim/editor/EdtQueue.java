package org.opentrafficsim.editor;

import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

import org.djutils.logger.CategoryLogger;

/**
 * Replacement for {@link SwingUtilities#invokeLater(Runnable)} for code that may be triggered by node events while modal bulk
 * work is done on a background thread, such as loading a file. While the editor is performing modal bulk work, the data
 * structure is only consistent for the bulk thread, so work that was posted to the EDT by listeners (e.g. validators that
 * coalesce updates) must not run yet. This class holds such work, and either posts it to the EDT in order once the bulk work is
 * complete, or discards it if the bulk work failed.
 * <p>
 * Outside of bulk work, this is equivalent to {@code SwingUtilities.invokeLater}.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public final class EdtQueue
{

    /** Lock for the state below. */
    private static final Object LOCK = new Object();

    /** Whether work is being held. */
    private static boolean holding = false;

    /** Held work, in order of submission. */
    private static List<Runnable> held = new ArrayList<>();

    /**
     * Generation of the hold state. Incremented when held work is discarded after failed bulk work, so that tasks that were
     * already posted to the EDT before the discard, but have not run yet, are discarded as well instead of running on the
     * abandoned data structure.
     */
    private static long generation = 0;

    /**
     * Runnable that is notified when held work is discarded instead of posted to the EDT. This allows work that coalesces
     * repeated requests to clear its state, so that later requests are not ignored.
     */
    public interface DiscardableRunnable extends Runnable
    {
        /**
         * Called on the EDT when this task is discarded instead of run.
         */
        default void discard()
        {
            //
        }
    }

    /**
     * Constructor.
     */
    private EdtQueue()
    {
        //
    }

    /**
     * Runs the runnable on the EDT, or holds it until {@link #release(boolean)} while performing modal bulk work. May be called
     * from any thread. Infrastructure that is needed to finish modal bulk work, such as disposing the loading dialog, must not
     * use this method, but {@link SwingUtilities#invokeLater(Runnable)}.
     * <p>
     * Whether work is held is determined both when it is submitted and when it is actually executed. The latter is essential
     * because work may have been submitted before bulk work started, while the bulk work waits for the EDT to process it. Such
     * work must not run while the data structure is being built on the bulk work thread either.
     * @param runnable runnable
     */
    public static void invokeLater(final Runnable runnable)
    {
        long submitted;
        synchronized (LOCK)
        {
            if (holding)
            {
                held.add(runnable);
                return;
            }
            submitted = generation;
        }
        SwingUtilities.invokeLater(() -> runWhenNotHolding(runnable, submitted));
    }

    /**
     * Runs the runnable if no work is being held, or holds it otherwise. This is called when the EDT actually processes a task,
     * which may be after modal bulk work has started. Discards the task if it was posted before failed modal bulk work
     * discarded held work.
     * @param runnable runnable
     * @param submitted generation at submission
     */
    private static void runWhenNotHolding(final Runnable runnable, final long submitted)
    {
        boolean stale;
        synchronized (LOCK)
        {
            stale = submitted != generation;
            if (!stale && holding)
            {
                held.add(runnable);
                return;
            }
        }
        if (stale)
        {
            if (runnable instanceof DiscardableRunnable task)
            {
                task.discard();
            }
            return;
        }
        runnable.run();
    }

    /**
     * Starts holding work. Call on the EDT before the modal bulk work thread starts.
     */
    static void hold()
    {
        synchronized (LOCK)
        {
            holding = true;
        }
    }

    /**
     * Stops holding modal bulk work. Call on the EDT after the bulk work thread is done. Held work is posted to the EDT in its
     * original order, so it runs after whatever the EDT is currently executing, or it is discarded. Calling this when not
     * holding does nothing.
     * @param run whether to run the held work, {@code false} to discard it, e.g. if the modal bulk work failed and the nodes it
     *            concerns were thrown away
     */
    static void release(final boolean run)
    {
        List<Runnable> work;
        long current;
        synchronized (LOCK)
        {
            if (!holding)
            {
                return;
            }
            holding = false;
            work = held;
            held = new ArrayList<>();
            if (!run)
            {
                // causes tasks that were already posted to the EDT before this discard to be discarded when they run
                generation++;
            }
            current = generation;
        }
        if (run)
        {
            for (Runnable runnable : work)
            {
                // Check again when the EDT processes it, in case a new load started meanwhile and is holding work again.
                SwingUtilities.invokeLater(() -> runWhenNotHolding(runnable, current));
            }
        }
        else
        {
            for (Runnable runnable : work)
            {
                if (runnable instanceof DiscardableRunnable task)
                {
                    try
                    {
                        task.discard();
                    }
                    catch (RuntimeException exception)
                    {
                        // one task failing to clean up must not prevent the others from cleaning up
                        CategoryLogger.always().warn(exception, "Exception while discarding held work");
                    }
                }
            }
        }
    }

}
