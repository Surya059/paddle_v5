package org.tensorflow.lite.examples.objectdetection.utils

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipHelper(private val context: Context) {

    companion object {
        private const val TAG = "ZipHelper"
        private const val BUFFER_SIZE = 1024
    }

    /**
     * Creates a zip file from the given files and folders
     * @param items List of files and folders to include in the zip
     * @param zipFileName Name of the zip file to create
     * @param onSuccess Callback called when zip creation is successful
     * @param onError Callback called when an error occurs
     */
    fun createZip(
        items: List<File>,
        zipFileName: String,
        onSuccess: (String) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                createZipUsingMediaStore(items, zipFileName, onSuccess, onError)
            } else {
                createZipUsingLegacyStorage(items, zipFileName, onSuccess, onError)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error creating zip: ${e.message}", e)
            onError("Failed to create zip: ${e.message}")
        }
    }

    /**
     * Creates zip using MediaStore API (Android 10+)
     */
    private fun createZipUsingMediaStore(
        items: List<File>,
        zipFileName: String,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val resolver: ContentResolver = context.contentResolver
        
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, zipFileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        
        val uri: Uri? = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
        
        uri?.let { zipUri ->
            try {
                resolver.openOutputStream(zipUri)?.use { outputStream ->
                    createZipContent(items, outputStream)
                }
                onSuccess("Zip created successfully in Downloads")
                Log.d(TAG, "Zip created using MediaStore: $zipFileName")
            } catch (e: Exception) {
                Log.e(TAG, "Error writing zip content: ${e.message}", e)
                onError("Failed to write zip content: ${e.message}")
            }
        } ?: run {
            Log.e(TAG, "Failed to create MediaStore entry")
            onError("Failed to create zip file entry")
        }
    }

    /**
     * Creates zip using legacy external storage (Android 9 and below)
     */
    private fun createZipUsingLegacyStorage(
        items: List<File>,
        zipFileName: String,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) {
                downloadsDir.mkdirs()
            }
            
            val zipFile = File(downloadsDir, zipFileName)
            
            FileOutputStream(zipFile).use { outputStream ->
                createZipContent(items, outputStream)
            }
            
            onSuccess("Zip created at: ${zipFile.absolutePath}")
            Log.d(TAG, "Zip created using legacy storage: ${zipFile.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "Error creating zip with legacy storage: ${e.message}", e)
            onError("Failed to create zip: ${e.message}")
        }
    }

    /**
     * Creates the actual zip content with proper directory structure
     */
    private fun createZipContent(items: List<File>, outputStream: OutputStream) {
        ZipOutputStream(BufferedOutputStream(outputStream)).use { zipOut ->
            items.forEach { item ->
                if (item.exists()) {
                    if (item.isDirectory) {
                        // Add directory with all its contents, preserving structure
                        addDirectoryToZipRecursive(zipOut, item, item.name + "/")
                    } else {
                        // Add single file to root
                        addFileToZip(zipOut, item, item.name)
                    }
                } else {
                    Log.w(TAG, "Item does not exist: ${item.absolutePath}")
                }
            }
        }
    }

    /**
     * Adds a single file to the zip
     */
    private fun addFileToZip(zipOut: ZipOutputStream, file: File, entryName: String) {
        if (!file.exists() || !file.isFile) return
        
        try {
            BufferedInputStream(FileInputStream(file), BUFFER_SIZE).use { bis ->
                val entry = ZipEntry(entryName)
                entry.time = file.lastModified()
                zipOut.putNextEntry(entry)
                
                val buffer = ByteArray(BUFFER_SIZE)
                var length: Int
                while (bis.read(buffer).also { length = it } > 0) {
                    zipOut.write(buffer, 0, length)
                }
                
                zipOut.closeEntry()
            }
            Log.d(TAG, "Added file to zip: $entryName")
        } catch (e: Exception) {
            Log.e(TAG, "Error adding file to zip: ${file.name}", e)
        }
    }

    /**
     * Recursively adds a directory and its contents to the zip with proper structure
     */
    private fun addDirectoryToZipRecursive(zipOut: ZipOutputStream, directory: File, basePath: String) {
        if (!directory.exists() || !directory.isDirectory) return
        
        try {
            // Create directory entry (ensure it ends with /)
            val dirPath = if (basePath.endsWith("/")) basePath else "$basePath/"
            val dirEntry = ZipEntry(dirPath)
            dirEntry.time = directory.lastModified()
            zipOut.putNextEntry(dirEntry)
            zipOut.closeEntry()
            Log.d(TAG, "Added directory entry: $dirPath")
            
            // Add all files and subdirectories
            val files = directory.listFiles()
            files?.forEach { file ->
                val entryName = dirPath + file.name
                
                if (file.isDirectory) {
                    // Recursively add subdirectory
                    addDirectoryToZipRecursive(zipOut, file, entryName + "/")
                } else {
                    // Add file with full path
                    addFileToZip(zipOut, file, entryName)
                }
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Error adding directory to zip: ${directory.name}", e)
        }
    }

    /**
     * Creates a zip with custom folder structure
     * @param itemsWithPaths Map of files to their desired paths in the zip
     */
    fun createZipWithCustomStructure(
        itemsWithPaths: Map<File, String>,
        zipFileName: String,
        onSuccess: (String) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                createCustomZipUsingMediaStore(itemsWithPaths, zipFileName, onSuccess, onError)
            } else {
                createCustomZipUsingLegacyStorage(itemsWithPaths, zipFileName, onSuccess, onError)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error creating custom zip: ${e.message}", e)
            onError("Failed to create zip: ${e.message}")
        }
    }

    private fun createCustomZipUsingMediaStore(
        itemsWithPaths: Map<File, String>,
        zipFileName: String,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val resolver: ContentResolver = context.contentResolver
        
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, zipFileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        
        val uri: Uri? = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
        
        uri?.let { zipUri ->
            try {
                resolver.openOutputStream(zipUri)?.use { outputStream ->
                    createCustomZipContent(itemsWithPaths, outputStream)
                }
                onSuccess("Custom zip created successfully in Downloads")
                Log.d(TAG, "Custom zip created using MediaStore: $zipFileName")
            } catch (e: Exception) {
                Log.e(TAG, "Error writing custom zip content: ${e.message}", e)
                onError("Failed to write zip content: ${e.message}")
            }
        } ?: run {
            Log.e(TAG, "Failed to create MediaStore entry for custom zip")
            onError("Failed to create zip file entry")
        }
    }

    private fun createCustomZipUsingLegacyStorage(
        itemsWithPaths: Map<File, String>,
        zipFileName: String,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) {
                downloadsDir.mkdirs()
            }
            
            val zipFile = File(downloadsDir, zipFileName)
            
            FileOutputStream(zipFile).use { outputStream ->
                createCustomZipContent(itemsWithPaths, outputStream)
            }
            
            onSuccess("Custom zip created at: ${zipFile.absolutePath}")
            Log.d(TAG, "Custom zip created using legacy storage: ${zipFile.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "Error creating custom zip with legacy storage: ${e.message}", e)
            onError("Failed to create zip: ${e.message}")
        }
    }

    /**
     * Creates custom zip content with specified folder structure
     */
    private fun createCustomZipContent(itemsWithPaths: Map<File, String>, outputStream: OutputStream) {
        ZipOutputStream(BufferedOutputStream(outputStream)).use { zipOut ->
            // Sort entries to ensure directories are created before their contents
            val sortedEntries = itemsWithPaths.toList().sortedBy { (_, zipPath) -> zipPath }
            
            sortedEntries.forEach { (file, zipPath) ->
                if (file.exists()) {
                    if (file.isDirectory) {
                        // Add directory with custom path, preserving internal structure
                        addDirectoryToZipWithCustomPath(zipOut, file, zipPath)
                    } else {
                        // Ensure parent directories exist
                        ensureParentDirectoriesExist(zipOut, zipPath)
                        // Add file with custom path
                        addFileToZip(zipOut, file, zipPath)
                    }
                } else {
                    Log.w(TAG, "Item does not exist: ${file.absolutePath}")
                }
            }
        }
    }

    /**
     * Adds a directory to zip with a custom base path
     */
    private fun addDirectoryToZipWithCustomPath(zipOut: ZipOutputStream, directory: File, customBasePath: String) {
        if (!directory.exists() || !directory.isDirectory) return
        
        // Ensure the base path ends with /
        val basePath = if (customBasePath.endsWith("/")) customBasePath else "$customBasePath/"
        
        try {
            // Create the base directory entry
            val dirEntry = ZipEntry(basePath)
            dirEntry.time = directory.lastModified()
            zipOut.putNextEntry(dirEntry)
            zipOut.closeEntry()
            Log.d(TAG, "Added custom directory entry: $basePath")
            
            // Recursively add contents
            addDirectoryContentsRecursive(zipOut, directory, basePath)
            
        } catch (e: Exception) {
            Log.e(TAG, "Error adding directory with custom path: ${directory.name}", e)
        }
    }

    /**
     * Recursively adds directory contents with proper path structure
     */
    private fun addDirectoryContentsRecursive(zipOut: ZipOutputStream, directory: File, currentPath: String) {
        val files = directory.listFiles() ?: return
        
        files.forEach { file ->
            val entryPath = currentPath + file.name
            
            if (file.isDirectory) {
                // Add subdirectory
                val subDirPath = "$entryPath/"
                try {
                    val dirEntry = ZipEntry(subDirPath)
                    dirEntry.time = file.lastModified()
                    zipOut.putNextEntry(dirEntry)
                    zipOut.closeEntry()
                    Log.d(TAG, "Added subdirectory entry: $subDirPath")
                    
                    // Recursively add subdirectory contents
                    addDirectoryContentsRecursive(zipOut, file, subDirPath)
                } catch (e: Exception) {
                    Log.e(TAG, "Error adding subdirectory: ${file.name}", e)
                }
            } else {
                // Add file
                addFileToZip(zipOut, file, entryPath)
            }
        }
    }

    /**
     * Ensures parent directories exist in the zip for a given file path
     */
    private fun ensureParentDirectoriesExist(zipOut: ZipOutputStream, filePath: String) {
        val parentPath = filePath.substringBeforeLast('/', "")
        if (parentPath.isNotEmpty()) {
            val dirs = parentPath.split('/').filter { it.isNotEmpty() }
            var currentPath = ""
            
            dirs.forEach { dir ->
                currentPath = if (currentPath.isEmpty()) dir else "$currentPath/$dir"
                val dirPath = "$currentPath/"
                
                try {
                    val dirEntry = ZipEntry(dirPath)
                    zipOut.putNextEntry(dirEntry)
                    zipOut.closeEntry()
                } catch (e: Exception) {
                    // Directory might already exist, which is fine
                }
            }
        }
    }

    /**
     * Utility function to get total size of items that will be zipped
     */
    fun calculateTotalSize(items: List<File>): Long {
        return items.sumOf { item ->
            if (item.exists()) {
                if (item.isDirectory) {
                    calculateDirectorySize(item)
                } else {
                    item.length()
                }
            } else {
                0L
            }
        }
    }

    private fun calculateDirectorySize(directory: File): Long {
        if (!directory.exists() || !directory.isDirectory) return 0L
        
        return directory.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    /**
     * Validates if all items exist and are accessible
     */
    fun validateItems(items: List<File>): List<String> {
        val errors = mutableListOf<String>()
        
        items.forEach { item ->
            when {
                !item.exists() -> errors.add("Item does not exist: ${item.absolutePath}")
                !item.canRead() -> errors.add("Cannot read item: ${item.absolutePath}")
                item.isDirectory && item.listFiles() == null -> 
                    errors.add("Cannot access directory contents: ${item.absolutePath}")
            }
        }
        
        return errors
    }
}
