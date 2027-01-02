package shop.fileboxbd.autobackup.di

import android.content.Context
import android.os.Build
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import shop.fileboxbd.autobackup.BuildConfig
import shop.fileboxbd.autobackup.core.crypto.KeystoreDbKey
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import shop.fileboxbd.autobackup.data.DataStoreKv
import shop.fileboxbd.autobackup.data.db.AppDb
import androidx.room.Room
import shop.fileboxbd.autobackup.telegram.DbKeyProvider
import shop.fileboxbd.autobackup.telegram.TdConfig
import shop.fileboxbd.autobackup.telegram.TransferDirs
import java.io.File
import java.util.Locale
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun tdConfig(@ApplicationContext ctx: Context) = TdConfig(
        databaseDir = File(ctx.filesDir, "tdlib").absolutePath,
        filesDir = File(ctx.filesDir, "tdlib-files").absolutePath,
        apiId = BuildConfig.TG_API_ID,
        apiHash = BuildConfig.TG_API_HASH,
        languageCode = Locale.getDefault().language.ifEmpty { "bn" },
        deviceModel = (Build.MANUFACTURER + " " + Build.MODEL).trim(),
        systemVersion = "Android " + Build.VERSION.RELEASE,
        appVersion = BuildConfig.VERSION_NAME,
    )

    @Provides
    @Singleton
    fun dbKey(@ApplicationContext ctx: Context): DbKeyProvider = KeystoreDbKey(ctx)

    @Provides
    @Singleton
    fun kv(@ApplicationContext ctx: Context): KeyValueStore = DataStoreKv(ctx)

    @Provides
    @Singleton
    fun dirs(@ApplicationContext ctx: Context) = TransferDirs(ctx.cacheDir)

    @Provides
    @Singleton
    fun db(@ApplicationContext ctx: Context): AppDb = Room.databaseBuilder(ctx, AppDb::class.java, "filebox.db").build()

    @Provides
    @Singleton
    fun indexDb(@ApplicationContext ctx: Context): shop.fileboxbd.autobackup.data.index.IndexDb =
        Room.databaseBuilder(ctx, shop.fileboxbd.autobackup.data.index.IndexDb::class.java, "index.db").build()

    @Provides fun remoteFileDao(db: shop.fileboxbd.autobackup.data.index.IndexDb) = db.remoteFiles()
    @Provides fun cloudFolderDao(db: shop.fileboxbd.autobackup.data.index.IndexDb) = db.cloudFolders()
    @Provides fun vaultDao(db: shop.fileboxbd.autobackup.data.index.IndexDb) = db.vault()

    @Provides fun folderDao(db: AppDb) = db.folders()
    @Provides fun fileDao(db: AppDb) = db.files()
    @Provides fun remoteDao(db: AppDb) = db.remote()
    @Provides fun usageDao(db: AppDb) = db.usage()
}
