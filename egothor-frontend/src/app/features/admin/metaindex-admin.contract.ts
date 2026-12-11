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

/** One member visible to this administrator under current physical management authority. */
export interface MetaIndexAdminMember {
  readonly physicalIndexId: string;
  readonly displayName: string;
  readonly weight: string;
}

/** Safe partial view of one owned metaindex definition. */
export interface MetaIndexAdminView {
  readonly id: string;
  readonly incarnationId: string;
  readonly name: string;
  readonly description: string;
  readonly revision: number;
  readonly prefetchPages: number;
  readonly members: readonly MetaIndexAdminMember[];
}

/** Physical index the current administrator may add or edit. */
export interface MetaIndexPhysicalCandidate {
  readonly indexId: string;
  readonly displayName: string;
}

/** Bounded list of groups visible to the current manager. */
export interface MetaIndexAdminList {
  readonly metaIndexes: readonly MetaIndexAdminView[];
}

/** Bounded list of physical targets the current manager may assign. */
export interface MetaIndexCandidateList {
  readonly indexes: readonly MetaIndexPhysicalCandidate[];
}

/** Parses one safe group view; rejects malformed or oversized membership data.
 * @param value untrusted JSON value
 */
export function parseMetaIndexAdminView(value: unknown): MetaIndexAdminView | undefined {
  if (!isRecord(value) || typeof value['id'] !== 'string'
    || typeof value['incarnationId'] !== 'string' || typeof value['name'] !== 'string'
    || typeof value['description'] !== 'string' || !safeRevision(value['revision'])
    || !safePrefetch(value['prefetchPages']) || !Array.isArray(value['members'])
    || value['members'].length > 64) {
    return undefined;
  }
  const members: MetaIndexAdminMember[] = [];
  for (const raw of value['members']) {
    if (!isRecord(raw) || typeof raw['physicalIndexId'] !== 'string'
      || typeof raw['displayName'] !== 'string' || typeof raw['weight'] !== 'string'
      || !validMetaIndexWeight(raw['weight'])) {
      return undefined;
    }
    members.push({
      physicalIndexId: raw['physicalIndexId'],
      displayName: raw['displayName'],
      weight: raw['weight']
    });
  }
  return {
    id: value['id'],
    incarnationId: value['incarnationId'],
    name: value['name'],
    description: value['description'],
    revision: value['revision'],
    prefetchPages: value['prefetchPages'],
    members
  };
}

/** Parses an authorized, bounded group inventory.
 * @param value untrusted JSON value
 */
export function parseMetaIndexAdminList(value: unknown): MetaIndexAdminList | undefined {
  if (!isRecord(value) || !Array.isArray(value['metaIndexes']) || value['metaIndexes'].length > 256) {
    return undefined;
  }
  const metaIndexes: MetaIndexAdminView[] = [];
  for (const raw of value['metaIndexes']) {
    const parsed = parseMetaIndexAdminView(raw);
    if (!parsed) {
      return undefined;
    }
    metaIndexes.push(parsed);
  }
  return { metaIndexes };
}

/** Parses the safe per-manager physical candidate inventory.
 * @param value untrusted JSON value
 */
export function parseMetaIndexCandidateList(value: unknown): MetaIndexCandidateList | undefined {
  if (!isRecord(value) || !Array.isArray(value['indexes']) || value['indexes'].length > 4096) {
    return undefined;
  }
  const indexes: MetaIndexPhysicalCandidate[] = [];
  for (const raw of value['indexes']) {
    if (!isRecord(raw) || typeof raw['indexId'] !== 'string'
      || typeof raw['displayName'] !== 'string') {
      return undefined;
    }
    indexes.push({ indexId: raw['indexId'], displayName: raw['displayName'] });
  }
  return { indexes };
}

/** Accepts the server's canonical bounded decimal weight without rounding user input.
 * @param value candidate decimal text
 */
export function validMetaIndexWeight(value: string): boolean {
  if (!/^(?:0|[1-9]\d{0,6})(?:\.\d{1,6})?$/.test(value)) {
    return false;
  }
  const number = Number(value);
  return Number.isFinite(number) && number >= 0.000001 && number <= 1_000_000;
}

function safeRevision(value: unknown): value is number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0;
}

function safePrefetch(value: unknown): value is number {
  return typeof value === 'number' && Number.isInteger(value) && value >= 1 && value <= 10;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}
