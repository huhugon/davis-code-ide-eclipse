package com.skax.davis.ui.diff.view;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.eclipse.jgit.diff.DiffAlgorithm;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.diff.EditList;
import org.eclipse.jgit.diff.RawText;
import org.eclipse.jgit.diff.RawTextComparator;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.LineBackgroundEvent;
import org.eclipse.swt.custom.LineBackgroundListener;
import org.eclipse.swt.custom.PaintObjectEvent;
import org.eclipse.swt.custom.PaintObjectListener;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.part.ViewPart;

/**
 * View for displaying git-style diffs using JGit
 */
public class GitDiffView extends ViewPart {

    public static final String ID = "com.skax.davis.ui.diff.view.GitDiffView";

    private StyledText diffText;
    private StyledText lineNumbers;
    private Label statusLabel;
    private Color addedLineColor;
    private Color removedLineColor;
    private Color lineNumberBgColor;

    @Override
    public void createPartControl(Composite parent) {
        Composite container = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        container.setLayout(layout);

        // Initialize colors
        Display display = parent.getDisplay();
        addedLineColor = new Color(display, 200, 255, 200);    // Light green
        removedLineColor = new Color(display, 255, 200, 200);  // Light red
        lineNumberBgColor = new Color(display, 240, 240, 240); // Light gray

        // Status label
        statusLabel = new Label(container, SWT.NONE);
        statusLabel.setText("Git Diff Sample View");
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Create horizontal composite for line numbers and diff text
        Composite diffContainer = new Composite(container, SWT.NONE);
        GridLayout diffLayout = new GridLayout(2, false);
        diffLayout.marginWidth = 0;
        diffLayout.marginHeight = 0;
        diffLayout.horizontalSpacing = 0;
        diffContainer.setLayout(diffLayout);
        diffContainer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Line numbers area
        lineNumbers = new StyledText(diffContainer, SWT.MULTI | SWT.V_SCROLL | SWT.RIGHT | SWT.BORDER);
        GridData lineNumData = new GridData(SWT.LEFT, SWT.FILL, false, true);
        lineNumData.widthHint = 50;
        lineNumbers.setLayoutData(lineNumData);
        lineNumbers.setEditable(false);
        lineNumbers.setEnabled(false);
        lineNumbers.setBackground(lineNumberBgColor);
        lineNumbers.setFont(org.eclipse.jface.resource.JFaceResources.getTextFont());

        // Diff display area
        diffText = new StyledText(diffContainer, SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
        diffText.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        diffText.setEditable(false);
        diffText.setFont(org.eclipse.jface.resource.JFaceResources.getTextFont());

        // Synchronize scrolling between line numbers and diff text
        diffText.getVerticalBar().addListener(SWT.Selection, event -> {
            lineNumbers.setTopIndex(diffText.getTopIndex());
        });

        // Add line background listener for diff coloring
        diffText.addLineBackgroundListener(new LineBackgroundListener() {
            @Override
            public void lineGetBackground(LineBackgroundEvent event) {
                try {
                    int lineIndex = diffText.getLineAtOffset(event.lineOffset);
                    String line = diffText.getLine(lineIndex);

                    if (line.startsWith("+") && !line.startsWith("+++")) {
                        event.lineBackground = addedLineColor;
                    } else if (line.startsWith("-") && !line.startsWith("---")) {
                        event.lineBackground = removedLineColor;
                    }
                } catch (Exception e) {
                    // Ignore errors during background painting
                }
            }
        });

        // Load sample diff
        loadSampleDiff();
    }

    @Override
    public void setFocus() {
        diffText.setFocus();
    }

    /**
     * Load and display a sample git diff
     */
    private void loadSampleDiff() {
        // Sample original text
        String oldText =
            "public class Example {\n" +
            "    private String oldField;\n" +
            "    \n" +
            "    public void method() {\n" +
            "        System.out.println(\"old\");\n" +
            "    }\n" +
            "}\n";

        // Sample modified text
        String newText =
            "public class Example {\n" +
            "    private String newField;\n" +
            "    private int counter;\n" +
            "    \n" +
            "    public void method() {\n" +
            "        System.out.println(\"new\");\n" +
            "    }\n" +
            "}\n";

        try {
            String diff = generateDiff(oldText, newText, "Example.java");
            diffText.setText(diff);
            updateLineNumbers(diffText.getLineCount());
            statusLabel.setText("String Diff Sample - Example.java");
        } catch (IOException e) {
            statusLabel.setText("Error: " + e.getMessage());
            diffText.setText("Failed to generate diff: " + e.getMessage());
        }
    }

    /**
     * Generate diff from two strings using JGit
     */
    private String generateDiff(String oldText, String newText, String fileName) throws IOException {
        RawText oldRawText = new RawText(oldText.getBytes());
        RawText newRawText = new RawText(newText.getBytes());

        // Calculate the differences
        EditList edits = DiffAlgorithm.getAlgorithm(DiffAlgorithm.SupportedAlgorithm.HISTOGRAM)
                .diff(RawTextComparator.DEFAULT, oldRawText, newRawText);

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            DiffFormatter formatter = new DiffFormatter(out);
            formatter.setContext(3); // 3 lines of context

            // Build diff header
            StringBuilder result = new StringBuilder();
            result.append("diff --git a/").append(fileName).append(" b/").append(fileName).append("\n");
            result.append("--- a/").append(fileName).append("\n");
            result.append("+++ b/").append(fileName).append("\n");

            // Format the edit list
            formatter.format(edits, oldRawText, newRawText);
            formatter.flush();

            result.append(out.toString("UTF-8"));

            formatter.close();
            return result.toString();
        }
    }

    /**
     * Update line numbers based on the number of lines in diff text
     */
    private void updateLineNumbers(int lineCount) {
        StringBuilder numbers = new StringBuilder();
        for (int i = 1; i <= lineCount; i++) {
            numbers.append(i);
            if (i < lineCount) {
                numbers.append("\n");
            }
        }
        lineNumbers.setText(numbers.toString());
    }

    /**
     * Public method to set diff from two strings
     */
    public void setDiff(String oldText, String newText, String fileName) {
        try {
            String diff = generateDiff(oldText, newText, fileName);
            diffText.setText(diff);
            updateLineNumbers(diffText.getLineCount());
            statusLabel.setText("Diff - " + fileName);
        } catch (IOException e) {
            statusLabel.setText("Error: " + e.getMessage());
            diffText.setText("Failed to generate diff: " + e.getMessage());
        }
    }

    @Override
    public void dispose() {
        // Dispose colors to avoid memory leaks
        if (addedLineColor != null && !addedLineColor.isDisposed()) {
            addedLineColor.dispose();
        }
        if (removedLineColor != null && !removedLineColor.isDisposed()) {
            removedLineColor.dispose();
        }
        if (lineNumberBgColor != null && !lineNumberBgColor.isDisposed()) {
            lineNumberBgColor.dispose();
        }
        super.dispose();
    }
}
