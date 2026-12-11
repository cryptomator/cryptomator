package org.cryptomator.common.cloud;

import dagger.Binds;
import dagger.Module;
import dagger.Provides;
import org.apache.commons.lang3.SystemUtils;

import javax.inject.Singleton;

@Module
public abstract class CloudModule {

	@Provides
	@Singleton
	static CloudFiles provideCloudFiles() {
		return SystemUtils.IS_OS_WINDOWS ? new WindowsCloudFiles() : new UnsupportedCloudFiles();
	}

	@Binds
	abstract PlaceholderDetector bindPlaceholderDetector(CloudFiles impl);

	@Binds
	abstract PinStateAccess bindPinStateAccess(CloudFiles impl);
}
