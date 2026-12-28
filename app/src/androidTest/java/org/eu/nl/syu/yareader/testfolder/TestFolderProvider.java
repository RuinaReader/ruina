/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.eu.nl.syu.yareader.testfolder;

import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * A folder of another app, as the user chooses it for the library. It belongs to the package of the tests and has a
 * process of its own, so the app under test needs a real permission. In Java, because Kotlin's library is only in the
 * app under test.
 */
public class TestFolderProvider extends DocumentsProvider {

    static final String ROOT = "root";
    private static final String[] COLUMNS = {
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
        Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
    };

    static File folder(Context context) {
        return new File(context.getFilesDir(), "library");
    }

    private File file(String id) {
        File folder = folder(getContext());
        return ROOT.equals(id) ? folder : new File(folder, id.substring(ROOT.length() + 1));
    }

    private void addRow(MatrixCursor rows, String id) throws FileNotFoundException {
        File file = file(id);
        if (!file.exists()) throw new FileNotFoundException(id);
        boolean isFolder = file.isDirectory();
        int flags = Document.FLAG_SUPPORTS_DELETE | Document.FLAG_SUPPORTS_RENAME
            | (isFolder ? Document.FLAG_DIR_SUPPORTS_CREATE : Document.FLAG_SUPPORTS_WRITE);
        rows.addRow(new Object[] {
            id, file.getName(), isFolder ? Document.MIME_TYPE_DIR : "application/octet-stream",
            flags, file.length(), file.lastModified(),
        });
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor queryRoots(String[] projection) {
        return new MatrixCursor(new String[] {Root.COLUMN_ROOT_ID});
    }

    @Override
    public Cursor queryDocument(String id, String[] projection) throws FileNotFoundException {
        MatrixCursor rows = new MatrixCursor(projection != null ? projection : COLUMNS);
        MatrixCursor all = new MatrixCursor(COLUMNS);
        addRow(all, id);
        copy(all, rows);
        return rows;
    }

    @Override
    public Cursor queryChildDocuments(String id, String[] projection, String order) throws FileNotFoundException {
        MatrixCursor rows = new MatrixCursor(projection != null ? projection : COLUMNS);
        MatrixCursor all = new MatrixCursor(COLUMNS);
        File[] files = file(id).listFiles();
        if (files == null) throw new FileNotFoundException(id);
        for (File file : files) addRow(all, id + "/" + file.getName());
        copy(all, rows);
        return rows;
    }

    private static void copy(MatrixCursor from, MatrixCursor to) {
        while (from.moveToNext()) {
            MatrixCursor.RowBuilder row = to.newRow();
            for (String column : to.getColumnNames()) {
                int index = from.getColumnIndex(column);
                if (index >= 0) row.add(column, from.getString(index));
            }
        }
    }

    @Override
    public boolean isChildDocument(String parent, String id) {
        return id.startsWith(parent + "/");
    }

    @Override
    public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.parseMode(mode));
    }

    /** As Android's own provider: a name that is taken gets a number. */
    @Override
    public String createDocument(String parent, String type, String name) throws FileNotFoundException {
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ending = dot > 0 ? name.substring(dot) : "";
        String free = name;
        for (int n = 1; new File(file(parent), free).exists(); n++) free = base + " (" + n + ")" + ending;
        File file = new File(file(parent), free);
        try {
            if (!(Document.MIME_TYPE_DIR.equals(type) ? file.mkdir() : file.createNewFile())) throw new FileNotFoundException(free);
        } catch (IOException e) {
            throw new FileNotFoundException(e.toString());
        }
        return parent + "/" + free;
    }

    @Override
    public String renameDocument(String id, String name) throws FileNotFoundException {
        File file = file(id);
        File target = new File(file.getParentFile(), name);
        if (target.exists() || !file.renameTo(target)) throw new FileNotFoundException(id);
        return id.substring(0, id.lastIndexOf('/') + 1) + name;
    }

    @Override
    public void deleteDocument(String id) throws FileNotFoundException {
        if (!delete(file(id))) throw new FileNotFoundException(id);
    }

    static boolean delete(File file) {
        File[] files = file.listFiles();
        if (files != null) for (File child : files) delete(child);
        return file.delete();
    }
}
