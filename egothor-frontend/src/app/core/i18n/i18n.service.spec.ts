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

import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import '@angular/compiler';

import {
  browserPreferredLanguage,
  languagePreferenceStorageKey,
  supportedLanguageOrDefault
} from './language-preferences';
import {
  readStoredLanguagePreference,
  storeLanguagePreference
} from './i18n.service';
import { translate } from './translations';

describe('frontend i18n and language preference policy', () => {
  it('selects Czech or English from browser preferences with English fallback', () => {
    assert.equal(browserPreferredLanguage(['cs-CZ', 'en-US']), 'cs');
    assert.equal(browserPreferredLanguage(['de-DE', 'en-GB']), 'en');
    assert.equal(browserPreferredLanguage(['de-DE']), 'en');
    assert.equal(supportedLanguageOrDefault('cs'), 'cs');
    assert.equal(supportedLanguageOrDefault('fr'), 'en');
  });

  it('renders representative English and Czech translations with key fallback', () => {
    assert.equal(translate('search.title', 'en'), 'Regulated search');
    assert.equal(translate('search.title', 'cs'), 'Regulované vyhledávání');
    assert.equal(translate('privacy.noticeTitle', 'cs'), 'Soukromí a úložiště');
    assert.equal(translate('sessionStatus.regionLabel', 'cs'), 'Stav relace');
    assert.equal(translate('admin.operationsTitle', 'en'), 'Operational status');
    assert.equal(translate('admin.operationsTitle', 'cs'), 'Operační stav');
    assert.equal(translate('recovery.confirmForm', 'en'), 'Complete account recovery form');
    assert.equal(translate('recovery.confirmForm', 'cs'), 'Formulář dokončení obnovy účtu');
    assert.equal(translate('search.contractNote', 'en').includes('/v1/'), false);
    assert.equal(translate('search.contractNote', 'cs').includes('/v1/'), false);
    assert.equal(translate('search.contractNote', 'en').includes('documentation demo index'), true);
    assert.equal(translate('search.contractNote', 'cs').includes('dokumentační demo index'), true);
    assert.equal(translate('missing.translation' as never, 'cs'), 'missing.translation');
  });

  it('persists only the non-secret language preference key', () => {
    const storage = new MemoryStorage();

    storeLanguagePreference('cs', storage);

    assert.equal(storage.getItem(languagePreferenceStorageKey), 'cs');
    assert.equal(readStoredLanguagePreference(storage), 'cs');
    assert.deepEqual(storage.keys(), [languagePreferenceStorageKey]);
    assert.equal(storage.containsSensitiveName(), false);
  });
});

class MemoryStorage implements Storage {
  private readonly values = new Map<string, string>();

  public get length(): number {
    return this.values.size;
  }

  public clear(): void {
    this.values.clear();
  }

  public getItem(key: string): string | null {
    return this.values.get(key) ?? null;
  }

  public key(index: number): string | null {
    return this.keys()[index] ?? null;
  }

  public removeItem(key: string): void {
    this.values.delete(key);
  }

  public setItem(key: string, value: string): void {
    this.values.set(key, value);
  }

  public keys(): string[] {
    return Array.from(this.values.keys()).sort();
  }

  public containsSensitiveName(): boolean {
    return this.keys().some((key) => {
      const normalized = key.toLowerCase();
      return normalized.includes('token')
        || normalized.includes('secret')
        || normalized.includes('password')
        || normalized.includes('totp')
        || normalized.includes('credential')
        || normalized.includes('api-key')
        || normalized.includes('apikey')
        || normalized.includes('session');
    });
  }
}
