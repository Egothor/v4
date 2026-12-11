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

import { randomBytes } from 'node:crypto';
import type { CacheItem, CacheProvider } from '@node-saml/node-saml';

export interface NormalizedEvidence {
  readonly providerId: string;
  readonly subjectId: string;
  readonly issuer: string;
  readonly audience: string;
  readonly attributesDigest: string;
  readonly displayName?: string;
  readonly email?: string;
}

interface Entry<T> {
  readonly value: T;
  readonly expiresAt: number;
  readonly createdAt: number;
}

export class BoundedRequestCache implements CacheProvider {
  private readonly entries = new Map<string, Entry<string>>();

  public constructor(
    private readonly ttlMs: number,
    private readonly maxEntries: number,
    private readonly now: () => number = Date.now
  ) {}

  public async saveAsync(key: string, value: string): Promise<CacheItem | null> {
    this.prune();
    if (this.entries.size >= this.maxEntries || this.entries.has(key)) {
      return null;
    }
    const createdAt = this.now();
    this.entries.set(key, {
      value,
      createdAt,
      expiresAt: createdAt + this.ttlMs
    });
    return { value, createdAt };
  }

  public async getAsync(key: string): Promise<string | null> {
    this.prune();
    return this.entries.get(key)?.value ?? null;
  }

  public async removeAsync(key: string | null): Promise<string | null> {
    if (key === null) {
      return null;
    }
    const existed = this.entries.delete(key);
    return existed ? key : null;
  }

  public size(): number {
    this.prune();
    return this.entries.size;
  }

  private prune(): void {
    const now = this.now();
    for (const [key, entry] of this.entries) {
      if (entry.expiresAt <= now) {
        this.entries.delete(key);
      }
    }
  }
}

export class SidecarSessionStore {
  private readonly sessions = new Map<string, Entry<NormalizedEvidence>>();

  public constructor(
    private readonly ttlMs: number,
    private readonly maxEntries: number,
    private readonly now: () => number = Date.now
  ) {}

  public create(evidence: NormalizedEvidence): string {
    this.prune();
    if (this.sessions.size >= this.maxEntries) {
      throw new Error('sidecar session capacity exceeded.');
    }
    const token = randomBytes(32).toString('base64url');
    const createdAt = this.now();
    this.sessions.set(token, {
      value: evidence,
      createdAt,
      expiresAt: createdAt + this.ttlMs
    });
    return token;
  }

  public get(token: string | undefined): NormalizedEvidence | undefined {
    this.prune();
    if (token === undefined || token.length > 256) {
      return undefined;
    }
    return this.sessions.get(token)?.value;
  }

  public size(): number {
    this.prune();
    return this.sessions.size;
  }

  private prune(): void {
    const now = this.now();
    for (const [key, entry] of this.sessions) {
      if (entry.expiresAt <= now) {
        this.sessions.delete(key);
      }
    }
  }
}
