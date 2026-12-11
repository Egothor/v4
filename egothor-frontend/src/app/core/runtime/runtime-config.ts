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

import { HttpClient } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable, catchError, map, of, shareReplay } from 'rxjs';

export interface RuntimeDocumentationLink {
  readonly label: string;
  readonly href: string;
}

export interface EgothorRuntimeConfig {
  readonly schema: 'egothor.runtime-config.v1';
  readonly deploymentName: string;
  readonly documentationLinks: readonly RuntimeDocumentationLink[];
}

export const runtimeConfigPath = '/assets/config/egothor-runtime-config.json';

export const defaultRuntimeConfig: EgothorRuntimeConfig = {
  schema: 'egothor.runtime-config.v1',
  deploymentName: 'EGOTHOR',
  documentationLinks: []
};

@Injectable({
  providedIn: 'root'
})
export class RuntimeConfigService {
  public readonly config$: Observable<EgothorRuntimeConfig>;

  public constructor(httpClient: HttpClient) {
    this.config$ = httpClient.get<unknown>(runtimeConfigPath).pipe(
      map((value) => parseRuntimeConfig(value)),
      catchError(() => of(defaultRuntimeConfig)),
      shareReplay({
        bufferSize: 1,
        refCount: true
      })
    );
  }
}

export function parseRuntimeConfig(value: unknown): EgothorRuntimeConfig {
  if (!isRecord(value) || value['schema'] !== 'egothor.runtime-config.v1') {
    return defaultRuntimeConfig;
  }
  const deploymentName = safeDisplayText(value['deploymentName'], defaultRuntimeConfig.deploymentName, 96);
  const documentationLinks = parseDocumentationLinks(value['documentationLinks']);
  return {
    schema: 'egothor.runtime-config.v1',
    deploymentName,
    documentationLinks
  };
}

function parseDocumentationLinks(value: unknown): readonly RuntimeDocumentationLink[] {
  if (!Array.isArray(value)) {
    return [];
  }
  const links: RuntimeDocumentationLink[] = [];
  for (const item of value.slice(0, 6)) {
    if (!isRecord(item)) {
      continue;
    }
    const label = safeDisplayText(item['label'], '', 64);
    const href = safeDocumentationHref(item['href']);
    if (label.length > 0 && href.length > 0) {
      links.push({
        label,
        href
      });
    }
  }
  return links;
}

function safeDisplayText(value: unknown, fallback: string, maximumLength: number): string {
  if (typeof value !== 'string') {
    return fallback;
  }
  const trimmed = value.trim();
  if (trimmed.length === 0 || trimmed.length > maximumLength || containsSecretLikeText(trimmed)) {
    return fallback;
  }
  return trimmed;
}

function safeDocumentationHref(value: unknown): string {
  if (typeof value !== 'string') {
    return '';
  }
  const trimmed = value.trim();
  if (trimmed.length === 0 || trimmed.length > 160 || containsSecretLikeText(trimmed)) {
    return '';
  }
  if (trimmed.startsWith('/docs/') || trimmed.startsWith('/assets/docs/')) {
    return trimmed;
  }
  if (trimmed.startsWith('https://docs.example.com/')) {
    return trimmed;
  }
  return '';
}

function containsSecretLikeText(value: string): boolean {
  return /(?:secret|token|password|bearer|api[-_ ]?key|private[-_ ]?key|-----BEGIN)/i.test(value);
}

function isRecord(value: unknown): value is Readonly<Record<string, unknown>> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}
