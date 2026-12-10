package org.opentrafficsim.editor;

import java.util.concurrent.atomic.AtomicBoolean;

import org.djutils.exceptions.Throw;

/**
 * Coalesced running. Upon a {@link #request}, execution of the runnable is scheduled using {@link EdtQueue#invokeLater}. If
 * multiple requests arrive before execution, then they are coalesced in to a single execution.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.<br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * @author Wouter Schakel
 */
public class Coalesced
{

    /** Whether running is currently scheduled. */
    private final AtomicBoolean scheduled = new AtomicBoolean();

    /** Runnable. */
    private final Runnable runnable;

    /** Runnable to run when the scheduled execution is discarded. */
    private Runnable discardRunnable;

    /**
     * Constructor.
     * @param runnable runnable
     */
    public Coalesced(final Runnable runnable)
    {
        Throw.whenNull(runnable, "runnable");
        this.runnable = runnable;
    }

    /**
     * Sets a runnable to execute when a scheduled execution is discarded.
     * @param discardRunnable runnable to execute on discard
     * @return this coalesced instance for method chaining
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    public Coalesced onDiscard(final Runnable discardRunnable)
    {
        Throw.whenNull(discardRunnable, "discardRunnable");
        this.discardRunnable = discardRunnable;
        return this;
    }

    /**
     * Request execution of runnable.
     */
    public void request()
    {
        if (!this.scheduled.compareAndSet(false, true))
        {
            return;
        }
        EdtQueue.invokeLater(new EdtQueue.DiscardableRunnable()
        {
            @Override
            public void run()
            {
                Coalesced.this.scheduled.set(false);
                Coalesced.this.runnable.run();
            }

            @Override
            public void discard()
            {
                Runnable onDiscard = Coalesced.this.discardRunnable;
                if (onDiscard != null)
                {
                    onDiscard.run();
                }
            }
        });
    }

}
