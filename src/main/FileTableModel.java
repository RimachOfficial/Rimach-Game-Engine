package main;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;

import javax.swing.table.AbstractTableModel;

public class FileTableModel extends AbstractTableModel {
    private static final long serialVersionUID = 1L;

    private static final String[] COLUMN_NAMES = { "Name", "Size", "Type", "Last Modified" };
    private static final Class<?>[] COLUMN_TYPES = { String.class, String.class, String.class, String.class };

    private File[] files = new File[0];
    private SortKey sortKey = SortKey.NAME;
    private boolean sortAscending = true;

    public enum SortKey { NAME, SIZE, TYPE, DATE }

    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    public void setFiles(File[] fileArray) {
        if (fileArray != null) {
            files = fileArray;
        } else {
            files = new File[0];
        }
        sort();
        fireTableDataChanged();
    }

    public File getFileAt(int row) {
        if (row < 0 || row >= files.length) return null;
        return files[row];
    }

    public File[] getFiles() {
        return files;
    }

    // ---- Sort ----

    public void sortByColumn(int columnIndex, boolean ascending) {
        switch (columnIndex) {
            case 0: sortKey = SortKey.NAME; break;
            case 1: sortKey = SortKey.SIZE; break;
            case 2: sortKey = SortKey.TYPE; break;
            case 3: sortKey = SortKey.DATE; break;
        }
        sortAscending = ascending;
        sort();
        fireTableDataChanged();
    }

    public SortKey getSortKey() { return sortKey; }
    public boolean isSortAscending() { return sortAscending; }

    private void sort() {
        Arrays.sort(files, (a, b) -> {
            // Directories always first
            if (a.isDirectory() && !b.isDirectory()) return -1;
            if (!a.isDirectory() && b.isDirectory()) return 1;

            int cmp = 0;
            switch (sortKey) {
                case NAME:  cmp = a.getName().compareToIgnoreCase(b.getName()); break;
                case SIZE:  cmp = Long.compare(a.length(), b.length()); break;
                case TYPE:  cmp = extension(a).compareToIgnoreCase(extension(b)); break;
                case DATE:  cmp = Long.compare(a.lastModified(), b.lastModified()); break;
            }
            return sortAscending ? cmp : -cmp;
        });
    }

    private static String extension(File f) {
        String name = f.getName();
        int dot = name.lastIndexOf('.');
        return (dot < 0) ? "" : name.substring(dot + 1);
    }

    // ---- TableModel ----

    @Override public int getRowCount() { return files.length; }
    @Override public int getColumnCount() { return COLUMN_NAMES.length; }
    @Override public String getColumnName(int col) { return COLUMN_NAMES[col]; }
    @Override public Class<?> getColumnClass(int col) { return COLUMN_TYPES[col]; }

    @Override
    public Object getValueAt(int row, int col) {
        File f = files[row];
        switch (col) {
            case 0: return f.getName();
            case 1: return f.isDirectory() ? "" : formatSize(f.length());
            case 2: return f.isDirectory() ? "Folder" : extension(f).toUpperCase() + " File";
            case 3: return DATE_FORMAT.format(new Date(f.lastModified()));
        }
        return "";
    }

    // ---- Helpers ----

    public static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        String pre = "KMGTPE".charAt(exp - 1) + "B";
        return String.format("%.1f %s", bytes / Math.pow(1024, exp), pre);
    }
}