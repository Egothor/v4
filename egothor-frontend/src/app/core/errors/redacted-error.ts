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

export interface RedactedError {
  readonly title: string;
  readonly message: string;
  readonly category?: RedactedErrorCategory;
  readonly statusCode?: number;
  readonly errorCode?: string;
  readonly requestId?: string;
  readonly correlationId?: string;
  readonly retryable?: boolean;
}

export type RedactedErrorCategory =
  | 'authenticationRequired'
  | 'authorizationDenied'
  | 'backendUnavailable'
  | 'system';

export function hasOperationalReference(error: RedactedError): boolean {
  return Boolean(error.requestId || error.correlationId);
}

export interface ApiErrorResult {
  readonly ok: false;
  readonly statusCode: number;
  readonly error: RedactedError;
}

export interface ApiSuccessResult<T> {
  readonly ok: true;
  readonly statusCode: number;
  readonly body: T;
}

export type ApiResult<T> = ApiSuccessResult<T> | ApiErrorResult;

export interface ApiErrorEnvelope {
  readonly error: {
    readonly code?: unknown;
    readonly message?: unknown;
    readonly requestId?: unknown;
    readonly correlationId?: unknown;
    readonly retryable?: unknown;
    readonly details?: unknown;
  };
}

interface HeaderReader {
  readonly get: (name: string) => string | null;
}

export interface RedactedHttpErrorInput {
  readonly status?: unknown;
  readonly body?: unknown;
  readonly headers?: unknown;
}

export function parseRedactedHttpError(input: RedactedHttpErrorInput): RedactedError {
  const statusCode = safeStatusCode(input.status);
  const envelope = readErrorEnvelope(input.body);
  const requestId = safeString(envelope?.error.requestId) ?? safeHeader(input.headers, 'x-request-id');
  const correlationId = safeString(envelope?.error.correlationId) ?? safeHeader(input.headers, 'x-correlation-id');
  const errorCode = safeString(envelope?.error.code);
  const retryable = typeof envelope?.error.retryable === 'boolean' ? envelope.error.retryable : undefined;
  const title = titleForStatus(statusCode);

  return {
    title,
    message: messageForStatus(statusCode, envelope),
    category: categoryForStatus(statusCode),
    statusCode,
    errorCode,
    requestId,
    correlationId,
    retryable
  };
}

export function parseUnknownHttpError(error: unknown): RedactedError {
  if (isRecord(error)) {
    return parseRedactedHttpError({
      status: error['status'],
      body: error['error'],
      headers: error['headers']
    });
  }

  return parseRedactedHttpError({
    status: 0
  });
}

export function successResult<T>(statusCode: number, body: T): ApiSuccessResult<T> {
  return {
    ok: true,
    statusCode,
    body
  };
}

export function errorResult(statusCode: number, error: RedactedError): ApiErrorResult {
  return {
    ok: false,
    statusCode,
    error
  };
}

function readErrorEnvelope(body: unknown): ApiErrorEnvelope | undefined {
  if (!isRecord(body)) {
    return undefined;
  }

  const error = body['error'];
  if (!isRecord(error)) {
    return undefined;
  }

  return {
    error: {
      code: error['code'],
      message: error['message'],
      requestId: error['requestId'],
      correlationId: error['correlationId'],
      retryable: error['retryable'],
      details: error['details']
    }
  };
}

function titleForStatus(statusCode: number): string {
  if (statusCode === 401) {
    return 'Authentication required';
  }
  if (statusCode === 403 || statusCode === 404) {
    return 'Not available';
  }
  if (statusCode === 0) {
    return 'Backend unavailable';
  }
  return 'Request failed';
}

function messageForStatus(statusCode: number, envelope: ApiErrorEnvelope | undefined): string {
  const envelopeMessage = safeString(envelope?.error.message);
  if (envelopeMessage) {
    return envelopeMessage;
  }

  if (statusCode === 401) {
    return 'The current browser state is anonymous or lacks accepted transport credentials.';
  }
  if (statusCode === 403 || statusCode === 404) {
    return 'The requested resource is not available at the current authorization level.';
  }
  if (statusCode === 0) {
    return 'The backend endpoint could not be reached through the current origin.';
  }
  return 'The operation could not be completed. No raw backend details are available.';
}

function categoryForStatus(statusCode: number): RedactedErrorCategory {
  if (statusCode === 401) {
    return 'authenticationRequired';
  }
  if (statusCode === 403 || statusCode === 404) {
    return 'authorizationDenied';
  }
  if (statusCode === 0) {
    return 'backendUnavailable';
  }
  return 'system';
}

function safeStatusCode(value: unknown): number {
  if (typeof value === 'number' && Number.isInteger(value) && value >= 0 && value <= 599) {
    return value;
  }
  return 0;
}

function safeString(value: unknown): string | undefined {
  if (typeof value !== 'string') {
    return undefined;
  }

  const trimmed = value.trim();
  if (trimmed.length === 0) {
    return undefined;
  }

  if (trimmed.length > 256) {
    return trimmed.slice(0, 256);
  }

  return trimmed;
}

function safeHeader(headers: unknown, name: string): string | undefined {
  if (hasHeaderReader(headers)) {
    return safeString(headers.get(name));
  }
  return undefined;
}

function hasHeaderReader(value: unknown): value is HeaderReader {
  return isRecord(value) && typeof value['get'] === 'function';
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}
