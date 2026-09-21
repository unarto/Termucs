package cn.rbc.termuc;
import java.io.*;
import android.net.*;
import android.content.*;
import android.database.*;
import android.os.Build;
import android.os.Environment;
import android.provider.*;
import java.util.*;

import static android.provider.DocumentsContract.Document.*;

public class FileHelper {
	private final static Set<String> CODE_EXTENS;

	static {
		Set<String> exts = new HashSet<>();
		exts.add("c");
		exts.add("h");
		exts.add("hpp");
		exts.add("cpp");
		exts.add("cc");
		exts.add("cxx");
		exts.add("java");
		exts.add("kt");
		exts.add("js");
        exts.add("json");
		exts.add("xml");
		exts.add("txt");
		exts.add("sh");
		exts.add("py");
		exts.add("md");
		CODE_EXTENS = exts;
	}

	public static File resolveUriToFile(Context context, Uri uri) {
		if (uri == null) return null;
		String scheme = uri.getScheme();
		if ("file".equalsIgnoreCase(scheme)) {
			String path = uri.getPath();
			if (path != null) {
				return new File(path);
			}
		} else if ("content".equalsIgnoreCase(scheme)) {
			// 1. Coba periksa apakah DocumentUri dari SAF (Storage Access Framework)
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT && DocumentsContract.isDocumentUri(context, uri)) {
				String docId = DocumentsContract.getDocumentId(uri);
				if (docId != null) {
					if (docId.startsWith("primary:")) {
						File f = new File(Environment.getExternalStorageDirectory(), docId.substring(8));
						if (f.exists()) return f;
					} else if (docId.startsWith("/storage/") || docId.startsWith("/data/data/com.termux/")) {
						File f = new File(docId);
						if (f.exists()) return f;
					}
				}
			}

			// 2. Coba periksa apakah ada _data path yang valid di file system
			Cursor cursor = null;
			try {
				cursor = context.getContentResolver().query(uri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null);
				if (cursor != null && cursor.moveToFirst()) {
					int idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA);
					if (idx != -1) {
						String dataPath = cursor.getString(idx);
						if (dataPath != null) {
							File f = new File(dataPath);
							if (f.exists() && f.canRead()) {
								return f;
							}
						}
					}
				}
			} catch (Exception ignored) {
			} finally {
				if (cursor != null) cursor.close();
			}

			// 3. content:// yang tidak punya path file nyata: buat working copy lokal.
			File partialFile = null;
			try {
				String displayName = queryDisplayName(context, uri);
				if (displayName == null || displayName.isEmpty()) {
					displayName = "file_" + System.currentTimeMillis();
				}
                displayName = new File(displayName).getName().replace('\\', '_').replace('/', '_');
                String uniqueName = Integer.toHexString(uri.toString().hashCode()) + "_" + displayName;
				File targetDir = getImportedDir(context);
				if (!targetDir.exists() && !targetDir.mkdirs()) return null;
				File targetFile = new File(targetDir, uniqueName);
                partialFile = new File(targetDir, uniqueName + ".part");
                if (partialFile.exists()) partialFile.delete();

                try (InputStream in = context.getContentResolver().openInputStream(uri);
                     OutputStream out = new FileOutputStream(partialFile)) {
                    if (in == null) return null;
                    byte[] buf = new byte[8192];
                    int len;
                    while ((len = in.read(buf)) != -1) {
                        out.write(buf, 0, len);
                    }
                }

                if (targetFile.exists() && !targetFile.delete()) {
                    partialFile.delete();
                    return null;
                }
                if (!partialFile.renameTo(targetFile)) {
                    partialFile.delete();
                    return null;
                }
                return targetFile;
			} catch (Exception e) {
                if (partialFile != null) partialFile.delete();
				e.printStackTrace();
			}
		}
		return null;
	}


    private static File getImportedDir(Context context) {
        File dir = context.getExternalFilesDir("imported");
        if (dir == null) {
            dir = new File(context.getCacheDir(), "imported");
        }
        return dir;
    }

    public static boolean isImportedFile(Context context, File file) {
        if (context == null || file == null) return false;
        try {
            String dirPath = getImportedDir(context).getCanonicalPath() + File.separator;
            return file.getCanonicalPath().startsWith(dirPath);
        } catch (IOException ignored) {
            return false;
        }
    }

    public static void deleteImportedFile(Context context, File file) {
        if (isImportedFile(context, file) && file.exists()) {
            file.delete();
        }
    }

	public static String queryDisplayName(Context context, Uri uri) {
		Cursor cursor = null;
		try {
			cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
			if (cursor != null && cursor.moveToFirst()) {
				int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
				if (idx != -1) {
					return cursor.getString(idx);
				}
			}
		} catch (Exception ignored) {
		} finally {
			if (cursor != null) cursor.close();
		}
		return uri.getLastPathSegment();
	}

	public static boolean isTermuxFile(File f) {
		return f.getAbsolutePath().startsWith("/data/data/com.termux");
	}

	public final static List<FileItem> lists(File f, FileFilter filter) {
		if (!isTermuxFile(f)) {
			File[] fs = f.listFiles(filter);
			FileItem[] fis;
			if (fs == null || fs.length == 0)
				fis = new FileItem[0];
			else {
				fis = new FileItem[fs.length];
				for (int i=0,l=fs.length; i<l; i++) {
					File fi = fs[i];
					fis[i] = toFileItem(fi.isDirectory(), fi.getName());
				}
			}
			return Arrays.asList(fis);
		}
		Application app = Application.getInstance();
		ContentResolver sov = app.getContentResolver();
		Uri u = DocumentsContract.buildChildDocumentsUriUsingTree(app.treeUri, f.getAbsolutePath());
		Cursor cur = sov.query(u, new String[]{
			COLUMN_DOCUMENT_ID,
			COLUMN_MIME_TYPE
		},
		null, null, null);
		if (cur == null) return Arrays.asList(new FileItem[0]);
		ArrayList<FileItem> fis = new ArrayList<>(cur.getCount());
		if (cur.moveToFirst())
		do {
			File fi = new File(cur.getString(0));
			if (filter == null || filter.accept(fi))
				fis.add(toFileItem(MIME_TYPE_DIR.equals(cur.getString(1)), fi.getName()));
		} while (cur.moveToNext());
		cur.close();
		return fis;
	}

	private static FileItem toFileItem(boolean dir, String n) {
		int icon;
		if (dir)
			icon = R.drawable.ic_folder_24;
		else {
            int i = n.lastIndexOf(".");
			String suffix = i >= 0 ? n.substring(i+1) : null;
			icon = CODE_EXTENS.contains(suffix) ? R.drawable.ic_code_24 : R.drawable.ic_file_24;
		}
		return new FileItem(icon, n);
	}

	public final static InputStream openInputStream(File f) throws IOException {
		if (!isTermuxFile(f))
			return new FileInputStream(f);
		Application app = Application.getInstance();
		Uri uri = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getAbsolutePath());
		ContentResolver crv = app.getContentResolver();
		if (null == crv.query(uri, null, null, null, null)) {
			uri = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getParent());
			uri = DocumentsContract.createDocument(crv, uri, "text/plain", f.getName());
		}
		return crv.openInputStream(uri);
	}

	public final static OutputStream openOutputStream(File f) throws IOException {
		if (!isTermuxFile(f))
			return new FileOutputStream(f);
		Application app = Application.getInstance();
		Uri uri = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getAbsolutePath());
		ContentResolver crv = app.getContentResolver();
		if (null == crv.query(uri, null, null, null, null)) {
			uri = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getParent());
			uri = DocumentsContract.createDocument(crv, uri, "text/plain", f.getName());
		}
		return crv.openOutputStream(uri, "wt");
	}

	public final static long lastModified(File f) {
		if (!isTermuxFile(f))
			return f.lastModified();
		Application app = Application.getInstance();
		Uri uri = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getAbsolutePath());
		Cursor cur = app.getContentResolver().query(uri, new String[]{
			COLUMN_LAST_MODIFIED
		}, null, null, null);
		if (cur == null || !cur.moveToFirst()) return 0;
		long l = cur.getLong(0);
		cur.close();
		return l;
	}

	public final static long length(File f) {
		if (!isTermuxFile(f)) {
			return f.length();
		}
		Application app = Application.getInstance();
		Uri u = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getAbsolutePath());
		Cursor cur = app.getContentResolver().query(u, new String[]{
			COLUMN_SIZE
		}, null, null, null);
		long l = 0;
		if (cur != null) {
			if (cur.moveToFirst()) {
				l = cur.getLong(0);
			}
			cur.close();
		}
		return l;
	}

	public final static boolean isDirectory(File f) {
		if (!isTermuxFile(f))
			return f.isDirectory();
		Application app = Application.getInstance();
		Uri u = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getAbsolutePath());
		Cursor cur = app.getContentResolver().query(u, new String[]{
														COLUMN_MIME_TYPE
													}, null, null, null);
		boolean isd = false;
		if (cur != null) {
			if (cur.moveToFirst())
				isd = MIME_TYPE_DIR.equals(cur.getString(0));
			cur.close();
		}
		return isd;
	}

	public final static boolean isFile(File f) {
		if (!isTermuxFile(f))
			return f.isFile();
		Application app = Application.getInstance();
		Uri u = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getAbsolutePath());
		Cursor cur = app.getContentResolver().query(u, new String[]{
			COLUMN_MIME_TYPE
		}, null, null, null);
		boolean isd = false;
		if (cur != null) {
			if (cur.moveToFirst())
				isd = !MIME_TYPE_DIR.equals(cur.getString(0));
			cur.close();
		}
		return isd;
	}

	public final static Object[] queryFile(File f, String[] projs) {
		if (isTermuxFile(f)) {
			Application app = Application.getInstance();
			Uri u = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getAbsolutePath());
			Cursor cur = app.getContentResolver().query(u, projs, null, null, null);
			Object[] ret = null;
			if (cur == null) return ret;
			if (cur.moveToFirst()) {
				ret = new Object[projs.length];
				for (int i=0;i<projs.length;i++) {
					Object j;
					switch (cur.getType(i)) {
						case Cursor.FIELD_TYPE_INTEGER:
							j = cur.getLong(i);
							break;
						case Cursor.FIELD_TYPE_FLOAT:
							j = cur.getDouble(i);
							break;
						case Cursor.FIELD_TYPE_STRING:
							j = cur.getString(i);
							break;
						default:
							j = null;
							break;
					}
					ret[i] = j;
				}
			}
			cur.close();
			return ret;
		}
		Object[] ret = new Object[projs.length];
		for (int i=0;i<projs.length;i++) {
			switch (projs[i]) {
				case COLUMN_DISPLAY_NAME:
					ret[i] = f.getName();
					break;
				case COLUMN_SIZE:
					ret[i] = f.length();
					break;
				case COLUMN_LAST_MODIFIED:
					ret[i] = f.lastModified();
					break;
				case COLUMN_DOCUMENT_ID:
					ret[i] = f.getAbsolutePath();
					break;
				case COLUMN_MIME_TYPE:
					ret[i] = f.isDirectory() ? MIME_TYPE_DIR : "text/plain";
					break;
			}
		}
		return ret;
	}

	public final static boolean removeFiles(File f) {
		if (!isTermuxFile(f)) {
			return removeCommonFiles(f);
		}
		Application app = Application.getInstance();
		Uri u = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getAbsolutePath());
		ContentResolver crv = app.getContentResolver();
		Cursor cur = crv.query(u, new String[] {
			COLUMN_DOCUMENT_ID,
			COLUMN_MIME_TYPE
		}, null, null, null);
		if (cur != null) {
			try {
				if (cur.moveToFirst()) {
					if (MIME_TYPE_DIR.equals(cur.getString(1)))
						removeTermuxFiles(crv, app.treeUri, f.getAbsolutePath());
					return DocumentsContract.deleteDocument(crv, DocumentsContract.buildDocumentUriUsingTree(app.treeUri, cur.getString(0)));
				}
			} catch (FileNotFoundException fne) {
				fne.printStackTrace();
			} finally {
				cur.close();
			}
		}
		return false;
	}

	private static boolean removeCommonFiles(File dir) {
		File[] fl = dir.listFiles();
		if (fl != null)
			for (File f:fl)
				removeCommonFiles(f);
		return dir.delete();
	}

	private static boolean removeTermuxFiles(ContentResolver crv, Uri tree, String dir) throws FileNotFoundException {
		Uri u = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir);
		Cursor cur = crv.query(u, new String[]{
			COLUMN_DOCUMENT_ID,
			COLUMN_MIME_TYPE
		}, null, null, null);
		boolean ret = true;
		if (cur != null) {
			if(cur.moveToFirst())
				do {
					String docId = cur.getString(0);
					if (MIME_TYPE_DIR.equals(cur.getString(1)))
						removeTermuxFiles(crv, tree, docId);
					ret &= DocumentsContract.deleteDocument(crv, DocumentsContract.buildDocumentUriUsingTree(tree, docId));
				} while(cur.moveToNext());
			cur.close();
		}
		return ret;
	}

	public static boolean createFile(File f, boolean isDir) throws IOException {
		if (!isTermuxFile(f)) {
			return isDir ? f.mkdir() : f.createNewFile();
		}
		Application app = Application.getInstance();
		ContentResolver crv = app.getContentResolver();
		Uri parent = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getParent());
		return null != DocumentsContract.createDocument(crv, parent, isDir ? MIME_TYPE_DIR : "text/plain", f.getName());
	}

	public static boolean rename(File f, String n) {
		if (!isTermuxFile(f)) {
			return f.renameTo(new File(f.getParentFile(), n));
		}
		Application app = Application.getInstance();
		ContentResolver crv = app.getContentResolver();
		Uri file = DocumentsContract.buildDocumentUriUsingTree(app.treeUri, f.getAbsolutePath());
		try {
			return null != DocumentsContract.renameDocument(crv, file, n);
		} catch (FileNotFoundException fne) {
			return false;
		} catch (UnsupportedOperationException uo) {
			return false;
		}
	}
}
