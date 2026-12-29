package shop.fileboxbd.autobackup.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [SourceFolder::class, LocalFile::class, RemoteCopy::class, DataUsage::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDb : RoomDatabase() {
    abstract fun folders(): FolderDao
    abstract fun files(): FileDao
    abstract fun remote(): RemoteDao
    abstract fun usage(): UsageDao
}
