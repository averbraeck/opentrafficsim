package org.opentrafficsim.editor;

import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.border.LineBorder;
import javax.swing.plaf.basic.BasicProgressBarUI;

import org.opentrafficsim.animation.Colors;
import org.opentrafficsim.animation.data.util.IconUtil;
import org.opentrafficsim.swing.gui.OtsSimulationPanel;

/**
 * Object that is part of {@link OtsEditor} and may be used to show dialogs.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class Dialogs
{

    /** Icon for in question dialog. */
    private static final Icon QUESTION_ICON = IconUtil.of("Question24.png").get();

    /** Icon for in description dialog. */
    private static final Icon DESCRIPTION_ICON = IconUtil.of("Information24.png").get();

    /** Icon for in warning dialog. */
    private static final Icon WARNING_ICON = IconUtil.of("Warning24.png").get();;

    /** Editor. */
    private final OtsEditor editor;

    /**
     * Constructor.
     * @param editor editor
     */
    public Dialogs(final OtsEditor editor)
    {
        this.editor = editor;
    }

    /**
     * Requests the user to confirm the deletion of a node. The default button is "Ok". The window popping up is considered
     * sufficient warning, and in this way a speedy succession of "del" and "enter" may delete a consecutive range of nodes to
     * be deleted.
     * @param node node.
     * @return {@code true} if the user confirms node removal.
     */
    public boolean confirmNodeRemoval(final XsdTreeNode node)
    {
        return JOptionPane.showConfirmDialog(this.editor, "Remove `" + node + "`?", "Remove?", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE, QUESTION_ICON) == JOptionPane.OK_OPTION;
    }

    /**
     * Shows a dialog in a modal pane to confirm discarding unsaved changes.
     * @return whether unsaved changes can be discarded.
     */
    public boolean confirmDiscardChanges()
    {
        return JOptionPane.showConfirmDialog(this.editor, "Discard unsaved changes?", "Discard unsaved changes?",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, QUESTION_ICON) == JOptionPane.OK_OPTION;
    }

    /**
     * Shows a dialog in a modal pane to confirm message.
     * @param message message to be confirmed
     * @return whether message was confirmed.
     */
    public boolean confirmGeneral(final String message)
    {
        return JOptionPane.showConfirmDialog(this.editor, message, "Please confirm", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE, QUESTION_ICON) == JOptionPane.OK_OPTION;
    }

    /**
     * Shows a dialog in a modal pane to confirm message with yes/no/cancel.
     * @param message message to be confirmed
     * @return whether message was confirmed.
     */
    public Optional<Boolean> confirmYesNo(final String message)
    {
        int ans = JOptionPane.showConfirmDialog(this.editor, message, "Please confirm", JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE, QUESTION_ICON);
        return Optional.ofNullable(
                ans == JOptionPane.CANCEL_OPTION || ans == JOptionPane.CLOSED_OPTION ? null : ans == JOptionPane.YES_OPTION);
    }

    /**
     * Shows a description in a modal pane.
     * @param description description.
     * @param title title of the window, may be {@code null} but typically is the name of the node or attribute
     */
    public void showDescription(final String description, final String title)
    {
        JOptionPane.showMessageDialog(this.editor, "<html><body><p style='width: 400px;'>" + description + "</p></body></html>",
                title == null ? "Description" : OtsSimulationPanel.separatedName(title), JOptionPane.INFORMATION_MESSAGE,
                DESCRIPTION_ICON);
    }

    /**
     * Show invalid message.
     * @param invalidMessage invalid message
     * @param title title, may be {@code null}
     */
    public void showInvalidMessage(final String invalidMessage, final String title)
    {
        JOptionPane.showMessageDialog(this.editor, invalidMessage,
                title == null ? "Invalid" : OtsSimulationPanel.separatedName(title), JOptionPane.INFORMATION_MESSAGE,
                DESCRIPTION_ICON);
    }

    /**
     * Show tree invalid.
     */
    public void showInvalidToRunMessage()
    {
        JOptionPane.showMessageDialog(this.editor, "The setup is not valid. Make sure no red nodes remain.",
                "Setup is not valid", JOptionPane.INFORMATION_MESSAGE, DESCRIPTION_ICON);
    }

    /**
     * Show input parameters have a circular dependency.
     * @param message exception message
     */
    public void showCircularInputParameters(final String message)
    {
        JOptionPane.showMessageDialog(this.editor, "Input parameters have a circular dependency: " + message,
                "Circular input parameter", JOptionPane.INFORMATION_MESSAGE, WARNING_ICON);
    }

    /**
     * Show message about invalid expression.
     * @param message exception message
     */
    public void showInvalidExpression(final String message)
    {
        JOptionPane.showMessageDialog(this.editor, "An expression is not valid: " + message, "Expression not valid",
                JOptionPane.INFORMATION_MESSAGE, WARNING_ICON);
    }

    /**
     * Show unable to run.
     */
    public void showUnableToRunFromTempFile()
    {
        JOptionPane.showMessageDialog(this.editor, "Unable to run, temporary file could not be saved.", "Unable to run",
                JOptionPane.INFORMATION_MESSAGE, WARNING_ICON);
    }

    /**
     * Ask to remove temporary file that could not be loaded.
     * @return whether temporary file may be removed
     */
    public boolean confirmRemoveRecentFile()
    {
        return JOptionPane.showConfirmDialog(this.editor,
                "File could not be loaded. Do you want to remove it from recent files?", "Remove from recent files?",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, QUESTION_ICON) == JOptionPane.OK_OPTION;
    }

    /**
     * Ask to clear recent files.
     * @return whether all recent files may be removed
     */
    public boolean confirmClearRecentFiles()
    {
        return JOptionPane.showConfirmDialog(this.editor, "Are you sure you want to clear the recent files?",
                "Clear recent files?", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE,
                QUESTION_ICON) == JOptionPane.OK_OPTION;
    }

    /**
     * Ask to load auto save file.
     * @param file file
     * @return whether to load auto save file, {@code true} means load, {@code false} means ok to delete, empty means do nothing
     */
    public Optional<Boolean> confirmLoadAutosaveFile(final File file)
    {
        int userInput = JOptionPane.showConfirmDialog(this.editor,
                "Autosave file " + file.getName() + " (" + new Date(file.lastModified())
                        + ") detected. Do you want to load this file? ('No' removes the file)",
                "Autosave file detected", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, QUESTION_ICON);
        return Optional.ofNullable(userInput == JOptionPane.OK_OPTION ? Boolean.TRUE
                : (userInput == JOptionPane.NO_OPTION ? Boolean.FALSE : null));
    }

    /**
     * Ask to remove auto save file (which could not be loaded).
     * @return whether to remove auto save file
     */
    public boolean confirmRemoveAutosaveFile()
    {
        return JOptionPane.showConfirmDialog(this.editor, "Autosave file could not be loaded. Do you want to remove it?",
                "Remove autosave?", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE,
                QUESTION_ICON) == JOptionPane.YES_OPTION;
    }

    /**
     * Shows a notification.
     * @param notification notification, should be short as it is also used as the dialog title
     */
    public void notification(final String notification)
    {
        notification(notification, notification);
    }

    /**
     * Shows a notification.
     * @param notification notification
     * @param title dialog title
     */
    public void notification(final String notification, final String title)
    {
        JOptionPane.showMessageDialog(this.editor, notification, OtsSimulationPanel.separatedName(title),
                JOptionPane.WARNING_MESSAGE, DESCRIPTION_ICON);
    }

    /**
     * Runs work on a background thread while a modal loading dialog blocks the editor. Must be called on the EDT. Returns when
     * the work is done and the dialog is disposed.
     * @param work work to do on a background thread; must not touch Swing or any state that the EDT reads meanwhile
     * @param onDone runs on the EDT after the dialog is disposed, also if the work failed; may be {@code null}
     * @param progressBar whether to show progress bar
     */
    void runModal(final Runnable work, final Runnable onDone, final boolean progressBar)
    {
        if (!SwingUtilities.isEventDispatchThread())
        {
            throw new IllegalStateException("runModal must be called on the event dispatch thread.");
        }
        JDialog dialog = new JDialog(this.editor, "Loading", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.setResizable(false);
        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        JLabel iconLabel = new JLabel();
        List<Icon> icons = new ArrayList<>();
        for (int i = 0; i < 6; i++)
        {
            icons.add(IconUtil.of(("Network24_" + i + ".png").replace("_5", "")).get()); // last one is not _5 but regular icon
        }
        panel.add(iconLabel, BorderLayout.WEST);
        Timer iconTimer = animateLabel(iconLabel, icons, 400, 800);
        panel.add(new JLabel("Loading, please wait..."), BorderLayout.CENTER);
        Timer progressTimer = null;
        if (progressBar)
        {
            JProgressBar bar = new JProgressBar(0, 100);
            bar.setUI(new BasicProgressBarUI());
            bar.setForeground(Colors.OTS_BLUE);
            bar.setBorder(new LineBorder(Colors.OTS_BLUE));
            panel.add(bar, BorderLayout.SOUTH);
            progressTimer = new Timer(100, e ->
            {
                double progress = this.editor.getWorker().getProgress();
                if (progress >= 0.0)
                {
                    // opening an include file adds to the total, so never show a decrease
                    bar.setValue(Math.max(bar.getValue(), (int) Math.round(progress * 100.0)));
                }
            });
            progressTimer.start();
        }
        Timer finalProgressTimer = progressTimer;
        dialog.addWindowListener(new WindowAdapter()
        {
            @Override
            public void windowClosed(final WindowEvent e)
            {
                iconTimer.stop();
                if (finalProgressTimer != null)
                {
                    finalProgressTimer.stop();
                }
            }
        });
        dialog.setContentPane(panel);
        dialog.pack();
        dialog.setLocationRelativeTo(this.editor);

        AtomicReference<Throwable> failure = new AtomicReference<>();
        try
        {
            this.editor.getWorker().scheduleWork(() ->
            {
                try
                {
                    work.run();
                }
                catch (Throwable throwable)
                {
                    failure.set(throwable);
                }
                finally
                {
                    // This should NOT run on EdtQueue, hence SwingUtilities.invokeLater() rather than EdtQueue.invokeLater().
                    SwingUtilities.invokeLater(dialog::dispose);
                }
            });
        }
        catch (RuntimeException exception) // e.g. RejectedExecutionException; the dialog would otherwise never close
        {
            failure.set(exception);
            dialog.dispose();
        }
        try
        {
            dialog.setVisible(true);
        }
        finally
        {
            if (onDone != null)
            {
                onDone.run();
            }
        }
        Throwable throwable = failure.get();
        if (throwable instanceof RuntimeException runtime)
        {
            throw runtime;
        }
        if (throwable instanceof Error error)
        {
            throw error;
        }
        if (throwable != null)
        {
            throw new IllegalStateException(throwable);
        }
    }

    /**
     * Runs work on a background thread while a modal loading dialog blocks the editor.
     * @param work work to do on a background thread
     * @param progressBar whether to show progress bar
     */
    void runModal(final Runnable work, final boolean progressBar)
    {
        runModal(work, null, progressBar);
    }

    /**
     * Animates a {@link JLabel} with a sequence of icons.
     * @param label label
     * @param icons icons
     * @param intervalMillis interval
     * @param lastIconIntervalMillis interval of last icon
     * @return timer of the update process, it will already be started
     */
    private static Timer animateLabel(final JLabel label, final List<? extends Icon> icons, final int intervalMillis,
            final int lastIconIntervalMillis)
    {
        label.setIcon(icons.get(0));
        final int[] index = {0};
        Timer timer = new Timer(intervalMillis, null);
        timer.setRepeats(false);
        timer.addActionListener(e ->
        {
            index[0] = (index[0] + 1) % icons.size();
            label.setIcon(icons.get(index[0]));
            int delay = index[0] == icons.size() - 1 ? lastIconIntervalMillis : intervalMillis;
            timer.setInitialDelay(delay);
            timer.restart();
        });
        timer.start();
        return timer;
    }

}
