package org.opentrafficsim.editor;

/**
 * Small wrapper around the notion of any changes being ignored. Any caller may invoke a batch, so long as it will also end it.
 * An implementation of this interface will than have to perform a pass over the scoped data of the changes for revalidation.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.<br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * @author Wouter Schakel
 */
public interface IgnoreChanges
{

    /**
     * Returns whether changes can currently be ignored.
     * @return whether changes can currently be ignored
     */
    boolean ignoreChanges();

    /**
     * Start a batch during which changes may be ignored.
     */
    void startBatch();

    /**
     * End a batch during which changes may be ignored.
     */
    void endBatch();

}
