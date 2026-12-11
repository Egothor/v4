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

import { DOCUMENT } from '@angular/common';
import { Inject, Injectable } from '@angular/core';
import { BehaviorSubject, Observable } from 'rxjs';

import {
  UiLanguage,
  browserPreferredLanguage,
  initialLanguage,
  languagePreferenceStorageKey,
  supportedLanguageOrDefault
} from './language-preferences';
import { TranslationKey, translate, translateWithParams } from './translations';

@Injectable({
  providedIn: 'root'
})
export class I18nService {
  private readonly selectedLanguage: BehaviorSubject<UiLanguage>;

  public readonly language$: Observable<UiLanguage>;

  public constructor(@Inject(DOCUMENT) private readonly documentRef: Document) {
    this.selectedLanguage = new BehaviorSubject<UiLanguage>(initialUiLanguage());
    this.language$ = this.selectedLanguage.asObservable();
    this.applyDocumentLanguage(this.selectedLanguage.getValue());
  }

  public currentLanguage(): UiLanguage {
    return this.selectedLanguage.getValue();
  }

  public setLanguage(language: UiLanguage): void {
    const supported = supportedLanguageOrDefault(language);
    this.selectedLanguage.next(supported);
    this.applyDocumentLanguage(supported);
    storeLanguagePreference(supported);
  }

  public text(key: TranslationKey): string {
    return translate(key, this.currentLanguage());
  }

  public textWithParams(key: TranslationKey, params: Readonly<Record<string, string>>): string {
    return translateWithParams(key, params, this.currentLanguage());
  }

  private applyDocumentLanguage(language: UiLanguage): void {
    this.documentRef.documentElement.lang = language;
  }
}

export function initialUiLanguage(): UiLanguage {
  const stored = readStoredLanguagePreference();
  if (stored) {
    return stored;
  }
  return browserPreferredLanguage(globalThis.navigator?.languages);
}

export function readStoredLanguagePreference(storage: Storage | undefined = safeLocalStorage()): UiLanguage | undefined {
  const value = safeStorageGet(storage, languagePreferenceStorageKey);
  if (value === undefined) {
    return undefined;
  }
  return supportedLanguageOrDefault(value);
}

export function storeLanguagePreference(language: UiLanguage, storage: Storage | undefined = safeLocalStorage()): void {
  safeStorageSet(storage, languagePreferenceStorageKey, language);
}

function safeLocalStorage(): Storage | undefined {
  try {
    return globalThis.localStorage;
  } catch {
    return undefined;
  }
}

function safeStorageGet(storage: Storage | undefined, key: string): string | undefined {
  if (!storage) {
    return undefined;
  }
  try {
    return storage.getItem(key) ?? undefined;
  } catch {
    return undefined;
  }
}

function safeStorageSet(storage: Storage | undefined, key: string, value: string): void {
  if (!storage) {
    return;
  }
  try {
    storage.setItem(key, value);
  } catch {
    // Language preference persistence is optional and non-security-critical.
  }
}
