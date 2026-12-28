package shop.fileboxbd.autobackup.core.license

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/** Place for a licence or activation check later (section 18). The first APK has none. */
interface LicenseGate {
    suspend fun isAllowed(): Boolean
}

@Singleton
class OpenLicenseGate @Inject constructor() : LicenseGate {
    override suspend fun isAllowed(): Boolean = true
}

@Module
@InstallIn(SingletonComponent::class)
abstract class LicenseModule {
    @Binds
    abstract fun bindLicenseGate(impl: OpenLicenseGate): LicenseGate
}
