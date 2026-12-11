/* *****************************************************************************
 * BSD 4-Clause License
 *
 * Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
 * LinkedIn: https://www.linkedin.com/in/leo-galambos/
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. All advertising materials mentioning features or use of this software must
 *    display the following acknowledgement:
 *    This product includes software developed by Leo Galambos.
 *
 * 4. Neither the name of the copyright holder nor the names of contributors may
 *    be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *****************************************************************************/

package org.egothor.server.internal.secrets;

/**
 * Safe diagnostics for monitored-directory key import controls.
 */
public enum MonitoredKeyImportDiagnostic {
    /**
     * Import completed successfully.
     */
    SUCCESS,
    /**
     * The request did not contain a single safe filename.
     */
    IMPORT_FILE_NAME_REJECTED,
    /**
     * The resolved file would leave the monitored import directory.
     */
    IMPORT_FILE_OUTSIDE_IMPORT_DIRECTORY,
    /**
     * The candidate file is a symbolic link.
     */
    IMPORT_FILE_SYMLINK_REJECTED,
    /**
     * The candidate is not a regular file.
     */
    IMPORT_FILE_NOT_REGULAR,
    /**
     * The candidate file exceeds the configured size bound.
     */
    IMPORT_FILE_TOO_LARGE,
    /**
     * The candidate file is empty and cannot represent key material.
     */
    IMPORT_FILE_EMPTY,
    /**
     * POSIX permission checks failed on this platform.
     */
    IMPORT_FILE_PERMISSION_REJECTED,
    /**
     * Ownership checks failed on this platform.
     */
    IMPORT_FILE_OWNER_REJECTED,
    /**
     * A required platform safety check is unavailable for this import path.
     */
    IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED,
    /**
     * The file was read but could not be removed before provider import.
     */
    IMPORT_FILE_DELETE_FAILED,
    /**
     * The provider rejected the import after the source file was deleted.
     */
    PROVIDER_IMPORT_FAILED,
    /**
     * The configured provider does not support import.
     */
    PROVIDER_IMPORT_UNSUPPORTED
}
