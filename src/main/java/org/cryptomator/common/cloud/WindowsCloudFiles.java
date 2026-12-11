package org.cryptomator.common.cloud;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.nio.charset.StandardCharsets.UTF_16LE;

/**
 * Windows implementation reading cloud placeholder state from the file attributes. Metadata only, never reads content.
 * <p>
 * Pin states are read and written as file attribute bits via {@code GetFileAttributesW} and {@code SetFileAttributesW}. A write happens only if the state read immediately before it is the expected one. Callers re-check right before a write that the path is a regular file inside the vault.
 */
class WindowsCloudFiles implements CloudFiles {

	private static final Logger LOG = LoggerFactory.getLogger(WindowsCloudFiles.class);

	@Override
	public AvailabilityState availabilityOf(Path file) {
		try {
			Object attributes = Files.getAttribute(file, "dos:attributes", LinkOption.NOFOLLOW_LINKS);
			return AttributeMapping.availability((Integer) attributes);
		} catch (Exception e) {
			return AvailabilityState.UNKNOWN;
		}
	}

	@Override
	public PinState pinStateOf(Path file) throws IOException {
		return AttributeMapping.pinState(Kernel32.getFileAttributes(file));
	}

	@Override
	public boolean setPinState(Path file, PinState expected, PinState state) throws IOException {
		// read immediately before the write; Windows offers no atomic compare-and-set for attributes
		int attributes = Kernel32.getFileAttributes(file);
		if (AttributeMapping.pinState(attributes) != expected) {
			return false;
		}
		Kernel32.setFileAttributes(file, AttributeMapping.withPinState(attributes, state));
		return true;
	}

	@Override
	public boolean supportsPinning(Path directory) {
		return CldApi.isInSyncRoot(directory);
	}

	@Override
	public boolean isPlatformSupported() {
		return true;
	}

	// see https://learn.microsoft.com/en-us/windows/win32/api/fileapi/nf-fileapi-getfileattributesw and https://learn.microsoft.com/en-us/windows/win32/api/fileapi/nf-fileapi-setfileattributesw
	private static class Kernel32 {

		private static final int INVALID_FILE_ATTRIBUTES = -1; // 0xFFFFFFFF
		private static final int EXTENDED_LENGTH_THRESHOLD = 248; // same threshold as the JDK uses for Win32 calls
		private static final String EXTENDED_LENGTH_PREFIX = "\\\\?\\";

		private static final Linker LINKER = Linker.nativeLinker();
		private static final SymbolLookup KERNEL32 = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());
		private static final StructLayout CALL_STATE_LAYOUT = Linker.Option.captureStateLayout();
		private static final VarHandle LAST_ERROR = CALL_STATE_LAYOUT.varHandle(MemoryLayout.PathElement.groupElement("GetLastError"));
		private static final MethodHandle GET_FILE_ATTRIBUTES = LINKER.downcallHandle(KERNEL32.findOrThrow("GetFileAttributesW"), FunctionDescriptor.of(JAVA_INT, ADDRESS), Linker.Option.captureCallState("GetLastError"));
		private static final MethodHandle SET_FILE_ATTRIBUTES = LINKER.downcallHandle(KERNEL32.findOrThrow("SetFileAttributesW"), FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT), Linker.Option.captureCallState("GetLastError"));

		static int getFileAttributes(Path file) throws IOException {
			try (var arena = Arena.ofConfined()) {
				var callState = arena.allocate(CALL_STATE_LAYOUT);
				var attributes = (int) GET_FILE_ATTRIBUTES.invokeExact(callState, win32Path(file, arena));
				if (attributes == INVALID_FILE_ATTRIBUTES) {
					throw new IOException("GetFileAttributesW failed with error " + (int) LAST_ERROR.get(callState, 0L));
				}
				return attributes;
			} catch (IOException e) {
				throw e;
			} catch (Throwable e) {
				throw new IOException("Failed to read file attributes", e);
			}
		}

		static void setFileAttributes(Path file, int attributes) throws IOException {
			try (var arena = Arena.ofConfined()) {
				var callState = arena.allocate(CALL_STATE_LAYOUT);
				if ((int) SET_FILE_ATTRIBUTES.invokeExact(callState, win32Path(file, arena), attributes) == 0) {
					throw new IOException("SetFileAttributesW failed with error " + (int) LAST_ERROR.get(callState, 0L));
				}
			} catch (IOException e) {
				throw e;
			} catch (Throwable e) {
				throw new IOException("Failed to write file attributes", e);
			}
		}

		// long ciphertext paths exceed MAX_PATH, so they need the extended-length prefix
		private static MemorySegment win32Path(Path file, Arena arena) {
			var path = file.toAbsolutePath().normalize().toString();
			if (path.length() >= EXTENDED_LENGTH_THRESHOLD && !path.startsWith(EXTENDED_LENGTH_PREFIX)) {
				path = path.startsWith("\\\\") ? EXTENDED_LENGTH_PREFIX + "UNC\\" + path.substring(2) : EXTENDED_LENGTH_PREFIX + path;
			}
			return arena.allocateFrom(path, UTF_16LE);
		}
	}

	// see https://learn.microsoft.com/en-us/windows/win32/api/cfapi/nf-cfapi-cfgetsyncrootinfobypath
	private static class CldApi {

		private static final int CF_SYNC_ROOT_INFO_BASIC = 0;
		private static final int BASIC_INFO_SIZE = 8; // CF_SYNC_ROOT_BASIC_INFO, a single LARGE_INTEGER
		private static final int S_OK = 0;
		private static final MethodHandle CF_GET_SYNC_ROOT_INFO_BY_PATH = lookup(); // null if cldapi.dll is not available

		private static MethodHandle lookup() {
			try {
				var cldapi = SymbolLookup.libraryLookup("cldapi.dll", Arena.global());
				return Linker.nativeLinker().downcallHandle(cldapi.findOrThrow("CfGetSyncRootInfoByPath"), FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, ADDRESS));
			} catch (RuntimeException e) {
				LOG.debug("Cloud files API not available.", e);
				return null;
			}
		}

		static boolean isInSyncRoot(Path directory) {
			if (CF_GET_SYNC_ROOT_INFO_BY_PATH == null) {
				return false;
			}
			try (var arena = Arena.ofConfined()) {
				var info = arena.allocate(BASIC_INFO_SIZE);
				var returnedLength = arena.allocate(JAVA_INT);
				var path = arena.allocateFrom(directory.toAbsolutePath().normalize().toString(), UTF_16LE);
				var hresult = (int) CF_GET_SYNC_ROOT_INFO_BY_PATH.invokeExact(path, CF_SYNC_ROOT_INFO_BASIC, info, BASIC_INFO_SIZE, returnedLength);
				LOG.debug("CfGetSyncRootInfoByPath returned 0x{}", Integer.toHexString(hresult));
				return hresult == S_OK;
			} catch (Throwable e) {
				LOG.debug("CfGetSyncRootInfoByPath failed.", e);
				return false;
			}
		}
	}
}
