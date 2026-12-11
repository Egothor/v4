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
 * Defines baseline markup extraction contracts for the Egothor dynamic barrel search kernel.
 *
 * <p>The module is a pre-ingest, control-plane boundary for Markdown, HTML, XML, and similar
 * baseline markup extractors. It defines immutable descriptors, resource limits, diagnostics, and
 * extracted field/value records. It includes bounded JDK StAX XML, dependency-free Markdown, and
 * ANTLR-generated search-oriented HTML baseline extractors. The ANTLR tool is build-time only; the
 * runtime module is required only by generated HTML parser code. The module does not tokenize text
 * into search terms, compute analyzer identity, perform ingest integration, execute queries,
 * publish persistent storage, or implement DOM, XPath, schema validation, XInclude, CommonMark
 * compatibility, MkDocs extension semantics, browser-grade HTML5 parsing, rendering-equivalent
 * HTML extraction, or heavy document-format parsing.</p>
 */
@SuppressWarnings("requires-automatic")
module org.egothor.kernel.analysis.markup {
    requires java.xml;
    requires org.antlr.antlr4.runtime;
    requires org.egothor.kernel.analysis.text;

    exports org.egothor.kernel.analysis.markup;
}
