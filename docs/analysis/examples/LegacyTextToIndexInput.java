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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.egothor.kernel.analysis.text.TextCharsetCandidate;
import org.egothor.kernel.analysis.text.TextCharsetCandidateTracker;
import org.egothor.kernel.analysis.text.TextCharsetDetectionSnapshot;

/**
 * Converts a fixed synthetic windows-1250 source to UTF-8 guidance-example input.
 */
public final class LegacyTextToIndexInput {

    private LegacyTextToIndexInput() {
    }

    /**
     * Converts a synthetic source and creates a new UTF-8 TSV file.
     *
     * @param arguments new TSV output path
     * @throws CharacterCodingException if the explicitly chosen decoder rejects the fixture
     */
    public static void main(final String[] arguments) throws CharacterCodingException {
        if (arguments.length != 1) {
            throw new IllegalArgumentException("Usage: NEW_TSV_PATH.");
        }
        final String original = "structured Prilis zlutoucky kun upel dabelske ody. "
                + "Příliš žluťoučký kůň úpěl ďábelské ódy.";
        final byte[] legacyBytes = original.getBytes(TextCharsetCandidate.WINDOWS_1250.charset());
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker();
        tracker.accept(legacyBytes, 0, legacyBytes.length);
        final TextCharsetDetectionSnapshot evidence = tracker.finish();
        if (evidence.isActive(TextCharsetCandidate.UTF_8)) {
            throw new AssertionError("Legacy fixture unexpectedly remained valid UTF-8.");
        }
        final String decoded = TextCharsetCandidate.WINDOWS_1250.charset().newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(legacyBytes)).toString();
        if (!decoded.equals(original)) {
            throw new AssertionError("Explicit legacy decoding changed the synthetic source.");
        }
        final byte[] utf8Bytes = decoded.getBytes(StandardCharsets.UTF_8);
        final String utf8RoundTrip = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(utf8Bytes)).toString();
        if (!utf8RoundTrip.equals(original)) {
            throw new AssertionError("UTF-8 conversion changed the synthetic source.");
        }
        final String record = "charset-001\tcharset-doc-001\tsource=synthetic-legacy\t"
                + utf8RoundTrip + "\n";
        try {
            Files.writeString(Path.of(arguments[0]), record, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        } catch (IOException | InvalidPathException | SecurityException exception) {
            System.err.println("Unable to create the example input file.");
            System.exit(2);
            return;
        }
        System.out.println("legacy-utf8-active=" + evidence.isActive(TextCharsetCandidate.UTF_8));
        System.out.println("evidence-best=" + evidence.bestCandidate().map(Enum::name).orElse("<none>"));
        System.out.println("selected-decoder=WINDOWS_1250");
        System.out.println("utf8-roundtrip=true");
        System.out.println("guidance-records=1");
    }
}
