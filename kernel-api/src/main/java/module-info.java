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

/**
 * Defines the public contracts of the Egothor dynamic barrel search kernel.
 *
 * <p>The module contains only stable API types. Runtime implementations, storage backends,
 * vectorized scoring kernels, and benchmark fixtures are intentionally kept outside this
 * module so that API consumers can depend on a compact and dependency-free contract artifact.
 * Analyzer contracts exported by {@code org.egothor.kernel.api.analysis} define descriptors,
 * deterministic compatibility identity, and low-allocation token stream interfaces; they do not
 * load analyzer implementations or perform tokenization.</p>
 */
module org.egothor.kernel.api {
    exports org.egothor.kernel.api;
    exports org.egothor.kernel.api.analysis;
    exports org.egothor.kernel.api.analysis.compatibility;
    exports org.egothor.kernel.api.barrel;
    exports org.egothor.kernel.api.configuration;
    exports org.egothor.kernel.api.diagnostics;
    exports org.egothor.kernel.api.exception;
    exports org.egothor.kernel.api.identity;
    exports org.egothor.kernel.api.indexing;
    exports org.egothor.kernel.api.lexicon;
    exports org.egothor.kernel.api.live;
    exports org.egothor.kernel.api.manifest;
    exports org.egothor.kernel.api.doc;
    exports org.egothor.kernel.api.dynamization;
    exports org.egothor.kernel.api.posting;
    exports org.egothor.kernel.api.query;
    exports org.egothor.kernel.api.scoring;
    exports org.egothor.kernel.api.schema;
    exports org.egothor.kernel.api.specialization;
    exports org.egothor.kernel.api.spi;
    exports org.egothor.kernel.api.storage;
    exports org.egothor.kernel.api.tanker;
    exports org.egothor.kernel.api.term;
    exports org.egothor.kernel.api.internal.identity to
            org.egothor.documentstore,
            org.egothor.server,
            org.egothor.kernel.resident;

    uses org.egothor.kernel.api.spi.PostingCodecProvider;
    uses org.egothor.kernel.api.spi.PostingLayoutPlannerProvider;
    uses org.egothor.kernel.api.spi.DynamizationStrategyProvider;
    uses org.egothor.kernel.api.spi.BarrelPlacementStrategyProvider;
    uses org.egothor.kernel.api.spi.ScoringKernelProvider;
    uses org.egothor.kernel.api.spi.StorageBackendProvider;
    uses org.egothor.kernel.api.spi.TermHashFunctionProvider;
}
