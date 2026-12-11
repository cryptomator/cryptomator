package org.cryptomator.common.cloud;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AttributeMappingTest {

	@ParameterizedTest
	@ValueSource(ints = {AttributeMapping.RECALL_ON_OPEN, AttributeMapping.RECALL_ON_DATA_ACCESS, AttributeMapping.OFFLINE})
	void testPlaceholderAttributesAreOnlineOnly(int attributes) {
		Assertions.assertEquals(AvailabilityState.ONLINE_ONLY, AttributeMapping.availability(attributes));
	}

	@Test
	void testNoPlaceholderAttributeIsLocal() {
		Assertions.assertEquals(AvailabilityState.LOCAL, AttributeMapping.availability(0x20));
	}
}
