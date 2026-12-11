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

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import org.egothor.kernel.analysis.text.TextCharsetCandidate;
import org.egothor.kernel.analysis.text.TextCharsetCandidateTracker;
import org.egothor.kernel.analysis.text.TextCharsetDetectionSnapshot;

/**
 * Compares heuristic charset evidence with an explicit caller-owned decode decision.
 */
public final class CharsetEvidenceExample {

    private CharsetEvidenceExample() {
    }

    /**
     * Runs synthetic ASCII and Central-European byte examples.
     *
     * @param arguments unused
     * @throws CharacterCodingException if the explicitly selected legacy decoder rejects its fixture
     */
    public static void main(final String[] arguments) throws CharacterCodingException {
        final byte[] ascii = "plain ascii text\n".getBytes(StandardCharsets.US_ASCII);
        final TextCharsetDetectionSnapshot asciiEvidence = inspect(ascii);
        System.out.println("ASCII ambiguous=" + asciiEvidence.ambiguous()
                + " best=" + asciiEvidence.bestCandidate().map(Enum::name).orElse("<none>"));

        final String original = "Prilis zlutoucky kun upel dabelske ody. "
                + "Příliš žluťoučký kůň úpěl ďábelské ódy.";
        final byte[] legacy = original.getBytes(TextCharsetCandidate.WINDOWS_1250.charset());
        final TextCharsetDetectionSnapshot legacyEvidence = inspect(legacy);
        System.out.println("Legacy UTF-8-active=" + legacyEvidence.isActive(TextCharsetCandidate.UTF_8)
                + " best=" + legacyEvidence.bestCandidate().map(Enum::name).orElse("<none>"));

        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(legacy));
            throw new AssertionError("Strict UTF-8 unexpectedly accepted the legacy bytes.");
        } catch (CharacterCodingException expected) {
            System.out.println("Strict UTF-8 admission=rejected");
        }

        // The caller explicitly authorizes this charset for the synthetic source.
        final String decoded = TextCharsetCandidate.WINDOWS_1250.charset().newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(legacy)).toString();
        System.out.println("Caller-selected decode matches source=" + decoded.equals(original));
    }

    private static TextCharsetDetectionSnapshot inspect(final byte[] bytes) {
        final TextCharsetCandidateTracker tracker = new TextCharsetCandidateTracker();
        tracker.accept(bytes, 0, bytes.length);
        return tracker.finish();
    }
}
