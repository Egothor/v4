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

package org.egothor.kernel.analysis;

import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;

/**
 * Standard bundled Radixor model catalog exposed by {@code kernel-analysis}.
 *
 * <p>The constants in this enum describe the Radixor 2.2.2 bundled language models supported by
 * the analyzer runtime. The enum is a convenience catalog only: enum names and ordinal values are
 * not analyzer identity, must not be persisted as compatibility evidence, and must not be used as a
 * substitute for the explicit descriptor fields returned by
 * {@link #toTokenFilterDescriptor(String, int)}. Analyzer identity is derived from the returned
 * {@link TokenFilterDescriptor}, which includes the Radixor dependency version, model source kind,
 * language/model identifier, portable resource identifier, trie fingerprint, reduction mode, and
 * behavior-affecting adapter policies.</p>
 *
 * <p>Instances are immutable and thread-safe. The embedded fingerprints are canonical SHA-256
 * fingerprints obtained from Radixor 2.2.2 {@code FrequencyTrie.getFingerprint()} for the standard
 * bundled trie loaded with the default reduction mode. Creating descriptors from this catalog does
 * not load Radixor models or consult a cache; model loading remains an analyzer compilation or
 * repository operation.</p>
 */
public enum RadixorBundledModel {
    /** Czech bundled Radixor model. */
    CS_CZ("cs", "CS_CZ", "cs_cz/stemmer.gz",
            "sha256:97e73cc4158bef816184c2bd0ee6c5aa2ad2be502aa015c3d7a4bd37c7d9b5bb"),
    /** Danish bundled Radixor model. */
    DA_DK("da", "DA_DK", "da_dk/stemmer.gz",
            "sha256:c2f76f04848bd14076eeb2cb3fd3c95d8b82ac962be08772ca907b7d259f100d"),
    /** German bundled Radixor model. */
    DE_DE("de", "DE_DE", "de_de/stemmer.gz",
            "sha256:cc85289470ec8fb591e0b54f1890b6224ecebc881bb0e118f3c8e3ffca11302f"),
    /** Spanish bundled Radixor model. */
    ES_ES("es", "ES_ES", "es_es/stemmer.gz",
            "sha256:80fe7cc481fee13fc590f60dbfa94b09e946dc989387a562cd0ca75eb27e55b2"),
    /** Persian bundled Radixor model. */
    FA_IR("fa", "FA_IR", "fa_ir/stemmer.gz",
            "sha256:77f1d68c30c7331e0b00ffcee2a5030f66d15ed6f55760e9baeff14cdbb1c88d"),
    /** Finnish bundled Radixor model. */
    FI_FI("fi", "FI_FI", "fi_fi/stemmer.gz",
            "sha256:e51e5c0434d857eb00fde2c3b5e0c5d02e6751ee0a1428540748e4a6e275a9fa"),
    /** French bundled Radixor model. */
    FR_FR("fr", "FR_FR", "fr_fr/stemmer.gz",
            "sha256:dfb939ff6aafa67ba8dbdfb7532fdb90d0d2966b7f4e2beb68115fafca9543e4"),
    /** Hebrew bundled Radixor model. */
    HE_IL("he", "HE_IL", "he_il/stemmer.gz",
            "sha256:88f92bb6c516c44116c17e659e8805adf0d549bb2ed5c31cd7ae0b7a5dd441dc"),
    /** Hungarian bundled Radixor model. */
    HU_HU("hu", "HU_HU", "hu_hu/stemmer.gz",
            "sha256:bb1d4608f523d42df3d24055c11918456b8983fa0c58b2eaddadc416f623451e"),
    /** Italian bundled Radixor model. */
    IT_IT("it", "IT_IT", "it_it/stemmer.gz",
            "sha256:90398e787db596a2bb225a87d04bfe518b362102d9e079fe0249bb90755aa6c5"),
    /** Norwegian Bokmal bundled Radixor model. */
    NB_NO("nb", "NB_NO", "nb_no/stemmer.gz",
            "sha256:ada41198941fd8fe1505e6098c2b69ba5d9ca06ee8422b56bc9e1fb6fd45b7d7"),
    /** Dutch bundled Radixor model. */
    NL_NL("nl", "NL_NL", "nl_nl/stemmer.gz",
            "sha256:d36791b190aa1a5d8e06ab796e04156d34055c5abcd80333a0e8926985b939f3"),
    /** Norwegian Nynorsk bundled Radixor model. */
    NN_NO("nn", "NN_NO", "nn_no/stemmer.gz",
            "sha256:b771e51141c55a989f8f837e0a6f2bc52dda8f0274b3a03c0e9fbbb3c39ff6a3"),
    /** Polish bundled Radixor model. */
    PL_PL("pl", "PL_PL", "pl_pl/stemmer.gz",
            "sha256:10a9f0925393e6de2c7025b032cac5572ed4911c8ad3cca16fc304a6f6bb6a3d"),
    /** Portuguese bundled Radixor model. */
    PT_PT("pt", "PT_PT", "pt_pt/stemmer.gz",
            "sha256:0f232f7505bd0da4bb0c4ab69bc3ed7b206f8ee173e6e50dbcfbcbe6eed7ce27"),
    /** Russian bundled Radixor model. */
    RU_RU("ru", "RU_RU", "ru_ru/stemmer.gz",
            "sha256:4639aae0ccdfc6475914808a00f865ca6ed0e03a36880842372aa9b19f2681a1"),
    /** Swedish bundled Radixor model. */
    SV_SE("sv", "SV_SE", "sv_se/stemmer.gz",
            "sha256:7ef8ace47b5f29f99fe19428d1cb889b78cec15baed9eb279f3a17c6e3f2c142"),
    /** Ukrainian bundled Radixor model. */
    UK_UA("uk", "UK_UA", "uk_ua/stemmer.gz",
            "sha256:ca6669fbf6287c0b06ceba698f57bb2b88f63195cca2ef561db0ee8bfd77dda3"),
    /** English bundled Radixor model. */
    US_UK("en", "US_UK", "us_uk/stemmer.gz",
            "sha256:a7afb036b17bd48a2b95e986f0436440ff7086244a36ee416409357d9f2e8b96"),
    /** Yiddish bundled Radixor model. */
    YI("yi", "YI", "yi/stemmer.gz",
            "sha256:15a234fde597c6216063aaacbd479851867365f756f5d9b7b5978c670fd5632e");

    /**
     * Default Radixor reduction mode used by the G2d adapter for standard bundled models.
     */
    public static final String DEFAULT_REDUCTION_MODE = "MERGE_SUBTREES_WITH_EQUIVALENT_RANKED_GET_ALL_RESULTS";

    private final String languageTag;
    private final String modelIdentifier;
    private final String modelResource;
    private final String modelFingerprint;

    RadixorBundledModel(
            final String languageTag,
            final String modelIdentifier,
            final String modelResource,
            final String modelFingerprint) {
        this.languageTag = languageTag;
        this.modelIdentifier = modelIdentifier;
        this.modelResource = modelResource;
        this.modelFingerprint = modelFingerprint;
    }

    /**
     * Finds a standard bundled model by its stable Radixor model identifier.
     *
     * @param modelIdentifier stable model identifier, for example {@code US_UK}
     * @return matching bundled model
     * @throws NullPointerException if {@code modelIdentifier} is {@code null}
     * @throws IllegalArgumentException if no bundled model has the supplied identifier
     */
    public static RadixorBundledModel forModelIdentifier(final String modelIdentifier) {
        Objects.requireNonNull(modelIdentifier, "modelIdentifier");
        for (RadixorBundledModel model : values()) {
            if (model.modelIdentifier.equals(modelIdentifier)) {
                return model;
            }
        }
        throw new IllegalArgumentException("Unsupported Radixor bundled model identifier: " + modelIdentifier);
    }

    /**
     * Creates the explicit Radixor filter descriptor for this standard bundled model.
     *
     * <p>The returned descriptor contains the full descriptor-visible model identity and policy
     * fields. This method does not load a Radixor model, does not touch any repository, and does not
     * use enum ordinal or Java object identity as analyzer identity.</p>
     *
     * @param version stable Radixor filter descriptor version
     * @param maxAlternatives maximum number of Radixor stem candidates selected per token
     * @return complete bundled Radixor descriptor
     * @throws NullPointerException if {@code version} is {@code null}
     * @throws IllegalArgumentException if {@code version} is invalid or {@code maxAlternatives} is
     *         not positive
     */
    public TokenFilterDescriptor toTokenFilterDescriptor(final String version, final int maxAlternatives) {
        return TokenFilterDescriptor.radixorStemBundledLanguage(
                version,
                new AnalyzerLanguage(this.languageTag),
                this.modelFingerprint,
                this.modelIdentifier,
                this.modelResource,
                maxAlternatives,
                DEFAULT_REDUCTION_MODE);
    }

    /**
     * Returns the analyzer language associated with this bundled model.
     *
     * @return analyzer language
     */
    public AnalyzerLanguage analyzerLanguage() {
        return new AnalyzerLanguage(this.languageTag);
    }

    /**
     * Returns the stable Radixor model identifier.
     *
     * @return model identifier
     */
    public String modelIdentifier() {
        return this.modelIdentifier;
    }

    /**
     * Returns the portable bundled model resource identifier.
     *
     * @return classpath resource identifier
     */
    public String modelResource() {
        return this.modelResource;
    }

    /**
     * Returns the Radixor 2.2.2 trie fingerprint for this standard bundled model.
     *
     * @return lowercase {@code sha256:<hex>} fingerprint
     */
    public String modelFingerprint() {
        return this.modelFingerprint;
    }

    /**
     * Returns the default reduction mode name used by the standard bundled descriptor factory.
     *
     * @return reduction mode name
     */
    public String reductionMode() {
        return DEFAULT_REDUCTION_MODE;
    }
}
