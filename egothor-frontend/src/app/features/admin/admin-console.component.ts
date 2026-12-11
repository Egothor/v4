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

import { AsyncPipe } from '@angular/common';
import { ChangeDetectorRef, Component, ElementRef, HostListener, OnDestroy, OnInit, ViewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Observable, Subscription, catchError, forkJoin, of, take, timeout } from 'rxjs';

import { I18nService } from '../../core/i18n/i18n.service';
import { UiLanguage, initialLanguage } from '../../core/i18n/language-preferences';
import { TranslatePipe } from '../../core/i18n/translate.pipe';
import { TranslationKey, translate } from '../../core/i18n/translations';
import type {
  ActiveRequestListResponse,
  ActiveRequestSummary,
  AdminCapabilities,
  ApiKeyInventoryResponse,
  ApiKeyIssueResponse,
  ApiKeySummary,
  AuditEventInventoryResponse,
  AuditEventSummary,
  AuthorizationLevelSummary,
  BrowserSessionMutationResponse,
  BrowserSessionSummary,
  DocumentServerPermissionGrant,
  DocumentServerPermissionName,
  DocumentServerPermissionPolicyRequest,
  DocumentServerPermissionPolicyResponse,
  DocumentServerPermissionPrincipalType,
  ExternalBindingInventoryResponse,
  ExternalBindingMutationResponse,
  ExternalBindingSummary,
  ExternalEnrollmentAdministrationResponse,
  ExternalEnrollmentPolicyMode,
  ExternalEnrollmentPolicySummary,
  ExternalEnrollmentSimulationSummary,
  PendingExternalEnrollmentSummary,
  GroupInventoryResponse,
  GroupSummary,
  IndexConfidentialityCompartmentRule,
  IndexConfidentialityReadRule,
  IndexConfidentialityWriteRule,
  IndexCreatePreset,
  IndexIntegrityReadRule,
  IndexIntegrityWriteRule,
  IndexSecurityInventoryResponse,
  IndexSecuritySummary,
  IndexLifecycleMutationResponse,
  KeyInventoryResponse,
  KeyProviderInventoryResponse,
  KeyProviderSummary,
  KeySummary,
  OperationalResult,
  PermissionCatalogResponse,
  PipelineComponentInventoryResponse,
  PipelineComponentPolicyResponse,
  PipelineComponentSummary,
  PipelineSimulationPolicy,
  PipelineSimulationResponse,
  PipelineTemplateBindResponse,
  PipelineTemplateDetailResponse,
  PipelineTemplateInventoryResponse,
  PipelineTemplateMutationResponse,
  PipelineTemplateState,
  PipelineTemplateSummary,
  RecoveryAdministrationResponse,
  RecoveryIssueResponse,
  RoleInventoryResponse,
  RoleSummary,
  SecurityMutationResponse,
  SubjectInventoryResponse,
  SubjectSummary,
  VisibleIndexSummary
} from './admin-api-contracts';
import { documentServerPermissionNames } from './admin-api-contracts';
import { ApiResult, RedactedError, errorResult } from '../../core/errors/redacted-error';
import { defaultSessionDisplayPolicy } from '../../core/session/session-display-policy';
import {
  FrontendSessionState,
  anonymousSessionState,
  safeSessionDisplay
} from '../../core/session/session-state';
import { SessionService } from '../../core/session/session.service';
import { AdminBackendApiService } from './admin-backend-api.service';
import { AdminConsoleNavigationComponent, AdminNavigationLabels } from './admin-console-navigation.component';
import { MetaindexAdminComponent } from './metaindex-admin.component';

/** Identifies the backend-backed administration domain used to load a navigation item. */
export type AdminConsolePage =
  | 'placeholder'
  | 'authStatus'
  | 'operations'
  | 'indexLifecycle'
  | 'metaindexAdministration'
  | 'subjects'
  | 'groups'
  | 'rolesPermissions'
  | 'sessionAssurance'
  | 'sessionAdministration'
  | 'recoveryAdministration'
  | 'indexSecurity'
  | 'documentServerPermissionPolicy'
  | 'apiKeyLifecycle'
  | 'externalIdentityAdministration'
  | 'pipelineAdministration'
  | 'keyAdministration'
  | 'auditAdministration'
  | 'accountSecurity';

/** Names a current-session capability hint; backend authorization remains authoritative. */
export type AdminCapabilityKey = keyof AdminCapabilities;

/** Describes one stable administrator navigation destination and its capability hint. */
export interface AdminConsoleNavigationItem {
  readonly id: string;
  readonly label: string;
  readonly summary: string;
  readonly page: AdminConsolePage;
  readonly capability: AdminCapabilityKey;
}

/** Groups related administrator destinations in the console navigation. */
export interface AdminConsoleNavigationGroup {
  readonly label: string;
  readonly items: readonly AdminConsoleNavigationItem[];
}

/** Represents a bounded index inventory request and its safe display state. */
export type AdminIndexLifecycleState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly indexes: readonly VisibleIndexSummary[];
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Represents a bounded inventory request with typed, display-safe items. */
export type AdminInventoryState<T> =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly items: readonly T[];
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Represents sanitized operational summaries returned by supported routes. */
export type AdminOperationsState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly activeRequests: readonly ActiveRequestSummary[];
      readonly diagnostics: OperationalResult;
      readonly readiness: OperationalResult;
      readonly liveness: OperationalResult;
      readonly reference?: string;
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Represents pipeline inventories and selected review or simulation results. */
export type AdminPipelineState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly components: readonly PipelineComponentSummary[];
      readonly templates: readonly PipelineTemplateSummary[];
      readonly selectedTemplate?: PipelineTemplateSummary;
      readonly simulation?: PipelineSimulationResponse;
      readonly bindResult?: PipelineTemplateBindResponse;
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Represents a bounded, redacted audit-event window and chain summary. */
export type AdminAuditState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly chainValid: boolean;
      readonly chainDiagnostic: string;
      readonly eventCount: number;
      readonly totalEventCount: number;
      readonly limit: number;
      readonly offset: number;
      readonly hasNewer: boolean;
      readonly hasOlder: boolean;
      readonly events: readonly AuditEventSummary[];
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Represents safe provider and key-reference inventories. */
export type AdminKeyState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly providers: readonly KeyProviderSummary[];
      readonly adminKeys: readonly KeySummary[];
      readonly ownKeys: readonly KeySummary[];
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Represents a domain-scoped document-server permission policy request. */
export type AdminDocumentServerPermissionPolicyState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly policy: DocumentServerPermissionPolicyResponse;
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Represents API-key inventory and optional display-once issuance custody. */
export type AdminApiKeyState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly apiKeys: readonly ApiKeySummary[];
      readonly oneTimeSecret?: string;
      readonly issuedApiKey?: ApiKeySummary;
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Represents the bounded browser-session administration inventory. */
export type AdminSessionAdministrationState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly sessions: readonly BrowserSessionSummary[];
      readonly lastMutation?: BrowserSessionMutationResponse;
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Represents one subject's governed recovery administration state. */
export type AdminRecoveryAdministrationState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly result: RecoveryAdministrationResponse;
      readonly oneTimeIssue?: RecoveryIssueResponse;
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Represents redacted external-binding and enrollment administration summaries. */
export type AdminExternalIdentityState =
  | {
      readonly kind: 'idle';
    }
  | {
      readonly kind: 'loading';
    }
  | {
      readonly kind: 'ready';
      readonly bindings: readonly ExternalBindingSummary[];
      readonly policies: readonly ExternalEnrollmentPolicySummary[];
      readonly enrollments: readonly PendingExternalEnrollmentSummary[];
      readonly simulation?: ExternalEnrollmentSimulationSummary;
    }
  | {
      readonly kind: 'unavailable';
      readonly message: string;
      readonly reference?: string;
    };

/** Captures the explicit index-template binding review before mutation. */
export interface PipelineBindingReview {
  readonly indexId: string;
  readonly templateId: string;
  readonly version: number;
  readonly descriptorFingerprint: string;
}

/** Captures the bounded key-reference operation awaiting confirmation. */
export interface KeyOperationReview {
  readonly operation: 'generate' | 'import' | 'assign' | 'disableOwn' | 'deleteOwn';
  readonly keyReferenceId: string;
  readonly ownerSubjectId?: string;
  readonly providerKind?: string;
  readonly algorithmId?: string;
  readonly filename?: string;
}

/** Captures a reviewed API-key operation without exposing a raw key in navigation state. */
export interface ApiKeyOperationReview {
  readonly operation: 'issue' | 'disable';
  readonly subjectId?: string;
  readonly verificationSecretRef?: string;
  readonly credentialId?: string;
  readonly notBefore?: string;
  readonly notAfter?: string;
}

/** Captures a reviewed browser-session invalidation target. */
export interface SessionOperationReview {
  readonly operation: 'invalidateSession' | 'invalidateSubject';
  readonly sessionId?: string;
  readonly subjectId?: string;
}

/** Captures a reviewed subject recovery operation and bounded inputs. */
export interface RecoveryOperationReview {
  readonly operation: 'updateContact' | 'issueRecovery' | 'invalidateRecovery';
  readonly subjectId: string;
  readonly contactValue?: string;
  readonly clearContact?: boolean;
  readonly validityMinutes?: number;
  readonly requireTotpRebind?: boolean;
}

/** Captures the request identifier for an explicit cancellation probe. */
export interface ActiveRequestCancellationReview {
  readonly requestId: string;
}

/** Names supported external-binding and enrollment mutation reviews. */
export type ExternalIdentityOperation =
  | 'createBinding'
  | 'updateBinding'
  | 'disableBinding'
  | 'createPolicy'
  | 'updatePolicy'
  | 'disablePolicy'
  | 'approveEnrollment'
  | 'rejectEnrollment'
  | 'expireEnrollment'
  | 'simulateEnrollment';

/** Captures safe external-identity inputs awaiting explicit confirmation. */
export interface ExternalIdentityOperationReview {
  readonly operation: ExternalIdentityOperation;
  readonly mappingId?: string;
  readonly subjectId?: string;
  readonly providerId?: string;
  readonly certificateFingerprintSha256?: string;
  readonly evidenceKindId?: string;
  readonly evidenceSchemaId?: string;
  readonly policyId?: string;
  readonly mode?: ExternalEnrollmentPolicyMode;
  readonly enrollmentId?: string;
}

/** Represents a safe, user-visible administrative operation outcome. */
export interface AdminOperationNotice {
  readonly kind: 'success' | 'error';
  readonly message: string;
  readonly reference?: string;
}

/** Names mutually exclusive in-flight console operations for UI progress state. */
export type AdminOperationName =
  | 'refresh'
  | 'create'
  | 'open'
  | 'close'
  | 'autoStart'
  | 'diagnostics'
  | 'fsck'
  | 'delete'
  | 'operationsRefresh'
  | 'pipelineRefresh'
  | 'pipelineMutation'
  | 'auditRefresh'
  | 'keyRefresh'
  | 'keyMutation'
  | 'apiKeyRefresh'
  | 'apiKeyMutation'
  | 'sessionRefresh'
  | 'sessionMutation'
  | 'recoveryRefresh'
  | 'recoveryMutation'
  | 'documentServerPolicyRefresh'
  | 'documentServerPolicyMutation'
  | 'activeRequestCancel'
  | 'externalIdentityRefresh'
  | 'externalIdentityMutation'
  | 'securityRefresh'
  | 'securityMutation';

const adminRefreshTimeoutMs = 15000;

/** Stable administrator destinations, grouped by the operator task they serve. */
export const adminConsoleNavigationGroups: readonly AdminConsoleNavigationGroup[] = [
  {
    label: 'Overview and operations',
    items: [
      {
        id: 'overview',
        label: 'Overview',
        summary: 'Route-backed operational health, diagnostics, and active request summaries.',
        page: 'operations',
        capability: 'operationsAdministration'
      },
      {
        id: 'health-readiness',
        label: 'Health and readiness',
        summary: 'Bounded liveness and readiness summaries from committed routes.',
        page: 'operations',
        capability: 'operationsAdministration'
      },
      {
        id: 'active-requests',
        label: 'Active requests',
        summary: 'Authorized view of sanitized active request summaries.',
        page: 'operations',
        capability: 'operationsAdministration'
      },
      {
        id: 'diagnostics-fsck',
        label: 'Server diagnostics',
        summary: 'Inspect the server diagnostics summary; index fsck remains under Indexes.',
        page: 'operations',
        capability: 'operationsAdministration'
      }
    ]
  },
  {
    label: 'Index management',
    items: [
      {
        id: 'indexes',
        label: 'Indexes',
        summary: 'List visible indexes and run supported lifecycle operations.',
        page: 'indexLifecycle',
        capability: 'indexLifecycle'
      },
      {
        id: 'metaindexes',
        label: 'Metaindexes',
        summary: 'Manage read-only search groups and their visible physical members.',
        page: 'metaindexAdministration',
        capability: 'metaIndexAdministration'
      },
      {
        id: 'create-index',
        label: 'Create index',
        summary: 'Create the supported standard plain-text index shape.',
        page: 'indexLifecycle',
        capability: 'indexLifecycle'
      },
      {
        id: 'auto-start',
        label: 'Auto-start',
        summary: 'Configure durable index-local auto-start through the supported route.',
        page: 'indexLifecycle',
        capability: 'indexLifecycle'
      }
    ]
  },
  {
    label: 'Security administration',
    items: [
      {
        id: 'subjects',
        label: 'Subjects',
        summary: 'List, create, disable, and update safe local subject security metadata.',
        page: 'subjects',
        capability: 'securityAdministration'
      },
      {
        id: 'groups',
        label: 'Groups',
        summary: 'List, create, disable, and manage bounded subject membership.',
        page: 'groups',
        capability: 'securityAdministration'
      },
      {
        id: 'roles-permissions',
        label: 'Roles and permissions',
        summary: 'List roles, inspect the permission catalog, and manage role assignment.',
        page: 'rolesPermissions',
        capability: 'securityAdministration'
      },
      {
        id: 'session-assurance',
        label: 'Session assurance',
        summary: 'Store reviewed session assurance policy updates through the supported route.',
        page: 'sessionAssurance',
        capability: 'securityAdministration'
      },
      {
        id: 'browser-sessions',
        label: 'Browser sessions',
        summary: 'Inventory and invalidate server-side browser sessions with super-admin authorization.',
        page: 'sessionAdministration',
        capability: 'securityAdministration'
      },
      {
        id: 'recovery-administration',
        label: 'Recovery administration',
        summary: 'Manage local-account recovery contact, state, issuance, and invalidation.',
        page: 'recoveryAdministration',
        capability: 'securityAdministration'
      }
    ]
  },
  {
    label: 'Access policy',
    items: [
      {
        id: 'index-acls',
        label: 'Index ACLs',
        summary: 'Review index owners, ACL principals, and supported ACL mutations.',
        page: 'indexSecurity',
        capability: 'accessPolicyAdministration'
      },
      {
        id: 'labels-integrity',
        label: 'Labels and integrity policy',
        summary: 'Review and update index confidentiality, integrity, and level metadata.',
        page: 'indexSecurity',
        capability: 'accessPolicyAdministration'
      },
      {
        id: 'conflict-policy',
        label: 'Conflict-of-interest policy',
        summary: 'Review and update conflict-of-interest and accepted-authentication policy.',
        page: 'indexSecurity',
        capability: 'accessPolicyAdministration'
      },
      {
        id: 'document-server-permission-policy',
        label: 'Document-server permission policy',
        summary: 'View and replace domain-scoped document-server permission policy through committed routes.',
        page: 'documentServerPermissionPolicy',
        capability: 'accessPolicyAdministration'
      }
    ]
  },
  {
    label: 'Identity and credentials',
    items: [
      {
        id: 'api-keys',
        label: 'API keys',
        summary: 'Issue, inventory, and disable operator API-key credentials through committed routes.',
        page: 'apiKeyLifecycle',
        capability: 'securityAdministration'
      },
      {
        id: 'account-security',
        label: 'Account security',
        summary: 'Find the route-backed local password recovery and reset lifecycle.',
        page: 'accountSecurity',
        capability: 'adminConsole'
      },
      {
        id: 'external-bindings',
        label: 'External identity bindings',
        summary: 'Manage normalized external identity bindings through committed routes.',
        page: 'externalIdentityAdministration',
        capability: 'securityAdministration'
      },
      {
        id: 'enrollment-provisioning',
        label: 'Enrollment/provisioning',
        summary: 'Review external enrollment policies, pending decisions, and simulation.',
        page: 'externalIdentityAdministration',
        capability: 'securityAdministration'
      },
      {
        id: 'mtls-trusted-proxy',
        label: 'mTLS / trusted proxy status',
        summary: 'Show current-session trusted proxy and mTLS status from safe session summaries only.',
        page: 'authStatus',
        capability: 'operationsAdministration'
      }
    ]
  },
  {
    label: 'Pipelines and keys',
    items: [
      {
        id: 'pipeline-templates',
        label: 'Pipeline templates',
        summary: 'Discover components, inspect templates, manage lifecycle, bind, and simulate.',
        page: 'pipelineAdministration',
        capability: 'pipelineAdministration'
      },
      {
        id: 'index-template-bindings',
        label: 'Index template bindings',
        summary: 'Bind a safe template snapshot to an index through the committed route.',
        page: 'pipelineAdministration',
        capability: 'pipelineAdministration'
      },
      {
        id: 'key-providers-inventory',
        label: 'Key providers and key inventory',
        summary: 'Inspect safe key-provider capabilities and key inventories.',
        page: 'keyAdministration',
        capability: 'keyProviderAdministration'
      }
    ]
  },
  {
    label: 'Audit',
    items: [
      {
        id: 'audit-summaries',
        label: 'Audit summaries',
        summary: 'Bounded redacted audit summary view from the committed audit-read route.',
        page: 'auditAdministration',
        capability: 'auditRead'
      }
    ]
  }
];

@Component({
  selector: 'egothor-admin-console',
  standalone: true,
  imports: [
    AsyncPipe,
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    AdminConsoleNavigationComponent,
    MetaindexAdminComponent,
    RouterLink,
    TranslatePipe
  ],
  templateUrl: './admin-console.component.html',
  styleUrl: './admin-console.component.scss',
  providers: [AdminBackendApiService]
})
/** Hosts capability-gated administration views within the lazy console route. */
export class AdminConsoleComponent implements OnDestroy, OnInit {
  @ViewChild(AdminConsoleNavigationComponent) private navigationComponent?: AdminConsoleNavigationComponent;
  private sessionReviewTrigger?: HTMLButtonElement;
  private sessionReviewHeading?: HTMLHeadingElement;

  @ViewChild('sessionReviewTitle')
  private set sessionReviewTitle(element: ElementRef<HTMLHeadingElement> | undefined) {
    this.sessionReviewHeading = element?.nativeElement;
    if (this.sessionReviewTrigger) {
      this.sessionReviewHeading?.focus();
    }
  }

  protected readonly displayPolicy = defaultSessionDisplayPolicy;
  protected readonly navigationGroups = adminConsoleNavigationGroups;
  protected readonly navigationLabels: AdminNavigationLabels = {
    group: (group: AdminConsoleNavigationGroup, language: UiLanguage): string =>
      this.navigationGroupLabel(group, language),
    item: (item: AdminConsoleNavigationItem, language: UiLanguage): string =>
      this.navigationItemLabel(item, language),
    summary: (item: AdminConsoleNavigationItem, language: UiLanguage): string =>
      this.navigationItemSummary(item, language)
  };
  protected readonly safeSessionDisplay = safeSessionDisplay;
  protected mobileNavigationOpen = false;
  protected readonly sessionState$: Observable<FrontendSessionState>;
  protected readonly language$: Observable<UiLanguage>;
  private readonly sessionStateSubscription: Subscription;
  protected readonly createPreset: IndexCreatePreset = 'STANDARD_PLAIN_TEXT_V1';
  protected readonly principalKinds = ['SUBJECT', 'GROUP', 'ROLE'] as const;
  protected autoStartByIndexId: Record<string, boolean> = {};
  protected createGroupDisplayName = '';
  protected createGroupId = '';
  protected createDisplayName = '';
  protected createIndexId = '';
  protected createOwnerSubjectId = '';
  protected createRoleId = '';
  protected createRolePermissions = '';
  protected createSubjectDisplayName = '';
  protected createSubjectId = '';
  protected createSubjectSecurityDomainId = 'default';
  protected createSubjectMaxClearanceLabel = 'PUBLIC';
  protected createSubjectMaxClearanceRank = 0;
  protected createSubjectCompartments = '';
  protected createSubjectIntegrityLabel = 'ORDINARY';
  protected createSubjectIntegrityRank = 0;
  protected disableGroupConfirmationById: Record<string, string> = {};
  protected disableRoleConfirmationById: Record<string, string> = {};
  protected disableSubjectConfirmationById: Record<string, string> = {};
  protected groupMembershipGroupId = '';
  protected groupMembershipSubjectId = '';
  protected indexAcceptedAuthAllowedEvidenceSchemaIds = '';
  protected indexAcceptedAuthAllowedMethods = '';
  protected indexAcceptedAuthAllowedProviderIds = '';
  protected indexAcceptedAuthAllowedProviderKindIds = '';
  protected indexAcceptedAuthAllowDevelopmentProviders = false;
  protected indexAcceptedAuthIndexId = '';
  protected indexAcceptedAuthMinimumAssuranceRank = 0;
  protected indexAcceptedAuthRejectPublicProviders = true;
  protected indexAcceptedAuthRequireMfa = false;
  protected indexAcceptedAuthRequireProductionEligibleProvider = true;
  protected indexAcceptedAuthServiceOnly = false;
  protected indexAclIndexId = '';
  protected indexAclPermission = '';
  protected indexAclPrincipalId = '';
  protected indexAclPrincipalKind: 'SUBJECT' | 'GROUP' | 'ROLE' = 'SUBJECT';
  protected indexConflictClass = '';
  protected indexConflictGroup = '';
  protected indexConflictIndexId = '';
  protected indexConflictPolicyEnabled = true;
  protected indexConfidentialityCompartments = '';
  protected indexConfidentialityCompartmentRule: IndexConfidentialityCompartmentRule = 'REQUIRE_ALL';
  protected indexConfidentialityIndexId = '';
  protected indexConfidentialityLevel = '';
  protected indexConfidentialityPolicyEnabled = true;
  protected indexConfidentialityRank = 0;
  protected indexConfidentialityReadRule: IndexConfidentialityReadRule = 'NO_READ_UP';
  protected indexConfidentialityWriteRule: IndexConfidentialityWriteRule = 'NO_WRITE_DOWN';
  protected indexIntegrityAllowedIngestProfiles = '';
  protected indexIntegrityIndexId = '';
  protected indexIntegrityLevel = '';
  protected indexIntegrityPolicyEnabled = true;
  protected indexIntegrityRank = 0;
  protected indexIntegrityReadRule: IndexIntegrityReadRule = 'NO_READ_DOWN';
  protected indexIntegrityTrustedIngestRequired = false;
  protected indexIntegrityWriteRule: IndexIntegrityWriteRule = 'NO_WRITE_UP';
  protected indexLevelConfidentialityLevels = '';
  protected indexLevelIndexId = '';
  protected indexLevelIntegrityLevels = '';
  protected indexOwnerSubjectId = '';
  protected indexOwnerTransferConfirmation = '';
  protected indexOwnerTransferIndexId = '';
  protected deleteConfirmationByIndexId: Record<string, string> = {};
  protected indexLifecycleState: AdminIndexLifecycleState = {
    kind: 'idle'
  };
  protected selectedLifecycleIndexId = '';
  protected operationsState: AdminOperationsState = {
    kind: 'idle'
  };
  protected pipelineState: AdminPipelineState = {
    kind: 'idle'
  };
  protected auditState: AdminAuditState = {
    kind: 'idle'
  };
  protected auditLimit = 20;
  protected auditOffset = 0;
  protected keyState: AdminKeyState = {
    kind: 'idle'
  };
  protected apiKeyState: AdminApiKeyState = {
    kind: 'idle'
  };
  protected sessionAdministrationState: AdminSessionAdministrationState = {
    kind: 'idle'
  };
  protected recoveryAdministrationState: AdminRecoveryAdministrationState = {
    kind: 'idle'
  };
  protected externalIdentityState: AdminExternalIdentityState = {
    kind: 'idle'
  };
  protected keyGenerateOwnerSubjectId = '';
  protected keyGenerateReferenceId = '';
  protected keyGenerateProviderKind = '';
  protected keyGenerateAlgorithmId = 'AES-256';
  protected keyImportFilename = '';
  protected keyImportOwnerSubjectId = '';
  protected keyImportReferenceId = '';
  protected keyImportProviderKind = '';
  protected keyImportAlgorithmId = 'AES-256';
  protected keyAssignReferenceId = '';
  protected keyAssignOwnerSubjectId = '';
  protected keyOwnReferenceId = '';
  protected keyOperationReview: KeyOperationReview | undefined;
  protected apiKeyIssueSubjectId = '';
  protected apiKeyIssueVerificationSecretRef = '';
  protected apiKeyIssueNotBefore = '';
  protected apiKeyIssueNotAfter = '';
  protected apiKeyDisableCredentialId = '';
  protected apiKeyOperationReview: ApiKeyOperationReview | undefined;
  protected selectedApiKeyCredentialId = '';
  protected sessionInventoryLimit = 50;
  protected selectedBrowserSessionId = '';
  protected sessionInvalidationSessionId = '';
  protected sessionInvalidationSubjectId = '';
  protected sessionOperationReview: SessionOperationReview | undefined;
  protected sessionMutationPending = false;
  protected activeRequestCancellationReview: ActiveRequestCancellationReview | undefined;
  protected recoverySubjectId = '';
  protected recoveryContactValue = '';
  protected recoveryClearContact = false;
  protected recoveryIssueValidityMinutes = 15;
  protected recoveryIssueRequireTotpRebind = false;
  protected recoveryStateSubjectId = '';
  protected recoveryOperationReview: RecoveryOperationReview | undefined;
  protected externalBindingMappingId = '';
  protected externalBindingSubjectId = '';
  protected externalBindingProviderId = 'trusted-proxy';
  protected externalBindingCertificateFingerprint = '';
  protected externalBindingEvidenceKindId = 'TRUSTED_PROXY_EXTERNAL';
  protected externalBindingEvidenceSchemaId = 'egothor.external.normalized.v1';
  protected externalPolicyId = '';
  protected externalPolicyProviderId = 'trusted-proxy';
  protected externalPolicyProviderKindId = 'TRUSTED_PROXY';
  protected externalPolicyEvidenceKindId = 'TRUSTED_PROXY_EXTERNAL';
  protected externalPolicyEvidenceSchemaId = 'egothor.external.normalized.v1';
  protected externalPolicyMode: ExternalEnrollmentPolicyMode = 'PENDING_APPROVAL';
  protected externalPolicyLimit = 20;
  protected externalEnrollmentLimit = 20;
  protected externalEnrollmentDecisionId = '';
  protected externalEnrollmentDecisionSubjectId = '';
  protected externalSimulationProviderId = 'trusted-proxy';
  protected externalSimulationCertificateFingerprint = '';
  protected externalSimulationEvidenceKindId = 'TRUSTED_PROXY_EXTERNAL';
  protected externalSimulationEvidenceSchemaId = 'egothor.external.normalized.v1';
  protected externalIdentityOperationReview: ExternalIdentityOperationReview | undefined;
  protected selectedExternalBindingId = '';
  protected selectedExternalPolicyId = '';
  protected selectedExternalEnrollmentId = '';
  protected selectedKeyReferenceId = '';
  protected selectedKeyProviderKind = '';
  protected indexSecurityState: AdminInventoryState<IndexSecuritySummary> = {
    kind: 'idle'
  };
  protected readonly documentServerPermissionNames = documentServerPermissionNames;
  protected documentServerPolicyState: AdminDocumentServerPermissionPolicyState = {
    kind: 'idle'
  };
  protected documentServerPolicyDomainId = '';
  protected documentServerPolicyEnabled = true;
  protected documentServerGrantPrincipalType: DocumentServerPermissionPrincipalType = 'SUBJECT';
  protected documentServerGrantPrincipalId = '';
  protected documentServerGrantPermissions: DocumentServerPermissionName[] = [];
  protected documentServerPolicyGrants: DocumentServerPermissionGrant[] = [];
  protected operationLoading: AdminOperationName | undefined;
  protected operationNotice: AdminOperationNotice | undefined;
  protected operationResult: OperationalResult | undefined;
  protected pipelineBindIndexId = '';
  protected pipelineBindTemplateId = '';
  protected pipelineBindVersion = 1;
  protected pipelineBindFingerprint = '';
  protected pipelineBindingReview: PipelineBindingReview | undefined;
  protected pipelinePolicyComponentId = '';
  protected pipelinePolicyConfirmation = '';
  protected pipelinePolicyValue: PipelineSimulationPolicy = 'ALLOWED';
  protected pipelineSimulationInput = '';
  protected pipelineSimulationTemplateId = '';
  protected pipelineTemplateConfirmationById: Record<string, string> = {};
  protected selectedAuditEventKey = '';
  protected selectedOperationsRequestId = '';
  protected permissionsState: AdminInventoryState<string> = {
    kind: 'idle'
  };
  protected roleAssignmentRoleId = '';
  protected roleAssignmentSubjectId = '';
  protected rolePermissionsRoleId = '';
  protected rolePermissionsValue = '';
  protected rolesState: AdminInventoryState<RoleSummary> = {
    kind: 'idle'
  };
  protected selectedItem = adminConsoleNavigationGroups[0].items[0];
  protected expandedNavigationGroups: Record<string, boolean> = {
    [adminConsoleNavigationGroups[0].label]: true
  };
  protected sessionAssuranceAllowedCompartments = '';
  protected sessionAssuranceAuthenticationMethods = 'API_KEY';
  protected sessionAssuranceEnabled = true;
  protected sessionAssuranceMaxClearanceLabel = 'PUBLIC';
  protected sessionAssuranceMaxClearanceRank = 0;
  protected sessionAssurancePolicyId = '';
  protected sessionAssuranceProviderIds = '';
  protected subjectSecurityCompartments = '';
  protected subjectSecurityIntegrityLabel = '';
  protected subjectSecurityIntegrityRank = 0;
  protected subjectSecurityMaxClearanceLabel = '';
  protected subjectSecurityMaxClearanceRank = 0;
  protected subjectSecuritySubjectId = '';
  protected subjectsState: AdminInventoryState<SubjectSummary> = {
    kind: 'idle'
  };
  protected groupsState: AdminInventoryState<GroupSummary> = {
    kind: 'idle'
  };
  private viewDestroyed = false;
  private viewInitialized = false;
  private readonly routeQuerySubscription?: Subscription;
  private currentSessionState: FrontendSessionState = anonymousSessionState;
  private requestedSectionId: string | null = null;
  private lastAppliedSectionId: string | null = null;

  public constructor(
    sessionService?: SessionService,
    private readonly backendApi?: AdminBackendApiService,
    private readonly i18nService?: I18nService,
    route?: ActivatedRoute,
    private readonly changeDetectorRef?: ChangeDetectorRef,
    private readonly router?: Router
  ) {
    this.sessionState$ = sessionService?.state$ ?? of(anonymousSessionState);
    this.language$ = this.i18nService?.language$ ?? of(initialLanguage);
    this.sessionStateSubscription = this.sessionState$.subscribe((state: FrontendSessionState) => {
      this.currentSessionState = state;
      this.lastAppliedSectionId = null;
      if (state.kind !== 'authenticated') {
        this.clearOneTimeApiKeySecret();
        this.clearOneTimeRecoverySecret();
      }
      if (this.viewInitialized) {
        this.selectNavigationItemFromRoute(this.requestedSectionId);
      }
    });
    this.routeQuerySubscription = route?.queryParamMap.subscribe((params) => {
      this.requestedSectionId = params.get('section');
      this.selectNavigationItemFromRoute(this.requestedSectionId);
      this.requestViewRender();
    });
  }

  public ngOnDestroy(): void {
    this.viewDestroyed = true;
    this.viewInitialized = false;
    this.sessionStateSubscription.unsubscribe();
    this.routeQuerySubscription?.unsubscribe();
  }

  public ngOnInit(): void {
    this.viewDestroyed = false;
    this.viewInitialized = true;
    this.selectNavigationItemFromRoute(this.requestedSectionId);
  }

  private requestViewRender(): void {
    if (this.viewDestroyed) {
      return;
    }
    this.changeDetectorRef?.markForCheck();
    if (this.viewInitialized) {
      this.changeDetectorRef?.detectChanges();
    }
  }

  protected selectItem(item: AdminConsoleNavigationItem): void {
    if (this.router) {
      void this.router.navigate(['/console'], { queryParams: { section: item.id } });
      return;
    }
    this.applySelectedItem(item);
  }

  private applySelectedItem(item: AdminConsoleNavigationItem): void {
    if (this.selectedItem.page === 'apiKeyLifecycle' && item.page !== 'apiKeyLifecycle') {
      this.clearOneTimeApiKeySecret();
    }
    if (this.selectedItem.page === 'recoveryAdministration' && item.page !== 'recoveryAdministration') {
      this.clearOneTimeRecoverySecret();
    }
    if (this.selectedItem.id !== item.id && this.selectedItem.page === 'externalIdentityAdministration') {
      this.externalIdentityOperationReview = undefined;
    }
    if (this.selectedItem.id !== item.id && this.selectedItem.page === 'pipelineAdministration') {
      this.pipelineBindingReview = undefined;
    }
    const returnMobileFocus = this.mobileNavigationOpen;
    this.selectedItem = item;
    this.lastAppliedSectionId = item.id;
    this.mobileNavigationOpen = false;
    if (returnMobileFocus) {
      this.navigationComponent?.focusMobileToggle();
    }
    this.expandNavigationGroupForItem(item);
    this.refreshSelectedItemIfIdle();
  }

  protected toggleMobileNavigation(): void {
    this.mobileNavigationOpen = !this.mobileNavigationOpen;
  }

  protected selectLifecycleIndex(indexId: string): void {
    this.selectedLifecycleIndexId = this.selectedLifecycleIndexId === indexId ? '' : indexId;
  }

  protected selectedLifecycleIndex(): VisibleIndexSummary | undefined {
    if (this.indexLifecycleState.kind !== 'ready') {
      return undefined;
    }
    return this.indexLifecycleState.indexes.find((index: VisibleIndexSummary) =>
      index.indexId === this.selectedLifecycleIndexId);
  }

  @HostListener('document:keydown.escape')
  protected closeMobileNavigation(): void {
    const returnMobileFocus = this.mobileNavigationOpen;
    this.mobileNavigationOpen = false;
    if (returnMobileFocus) {
      this.navigationComponent?.focusMobileToggle();
    }
  }

  protected navigationGroupExpanded(group: AdminConsoleNavigationGroup): boolean {
    return this.navigationGroupContainsSelectedItem(group) || this.expandedNavigationGroups[group.label] === true;
  }

  protected toggleNavigationGroup(group: AdminConsoleNavigationGroup): void {
    if (this.navigationGroupContainsSelectedItem(group)) {
      this.expandedNavigationGroups = {
        ...this.expandedNavigationGroups,
        [group.label]: true
      };
      return;
    }
    this.expandedNavigationGroups = {
      ...this.expandedNavigationGroups,
      [group.label]: !this.navigationGroupExpanded(group)
    };
  }

  private selectNavigationItemFromRoute(sectionId: string | null): void {
    if (this.currentSessionState.kind !== 'authenticated'
        || !this.currentSessionState.adminCapabilities.adminConsole) {
      return;
    }
    const requested = sectionId ? navigationItemById(sectionId) : undefined;
    const selected = requested && this.navigationItemAvailable(requested, this.currentSessionState)
      ? requested
      : this.firstAvailableNavigationItem();
    if (!selected) {
      return;
    }
    if (sectionId !== selected.id && this.router) {
      void this.router.navigate(['/console'], {
        queryParams: { section: selected.id },
        replaceUrl: true
      });
    }
    if (this.lastAppliedSectionId === selected.id && this.selectedItem.id === selected.id) {
      return;
    }
    this.applySelectedItem(selected);
  }

  private firstAvailableNavigationItem(): AdminConsoleNavigationItem | undefined {
    for (const group of this.navigationGroups) {
      const item = group.items.find((candidate: AdminConsoleNavigationItem) =>
        this.navigationItemAvailable(candidate, this.currentSessionState));
      if (item) {
        return item;
      }
    }
    return undefined;
  }

  protected visibleNavigationItems(group: AdminConsoleNavigationGroup): readonly AdminConsoleNavigationItem[] {
    return this.navigationGroupExpanded(group) ? group.items : [];
  }

  private refreshSelectedItemIfIdle(): void {
    const item = this.selectedItem;
    if (!this.navigationItemAvailable(item, this.currentSessionState)) {
      return;
    }
    if (item.page === 'operations' && this.operationsState.kind !== 'loading') {
      this.refreshOperations(false);
    }
    if (item.page === 'indexLifecycle' && this.indexLifecycleState.kind !== 'loading') {
      this.refreshIndexes(false);
    }
    if (item.page === 'indexLifecycle' && this.subjectsState.kind === 'idle') {
      this.refreshSubjects(false);
    }
    if (item.page === 'subjects' && this.subjectsState.kind !== 'loading') {
      this.refreshSubjects(false);
    }
    if (item.page === 'groups' && this.groupsState.kind !== 'loading') {
      this.refreshGroups(false);
    }
    if ((item.page === 'groups' || item.page === 'rolesPermissions') && this.subjectsState.kind === 'idle') {
      this.refreshSubjects(false);
    }
    if (item.page === 'rolesPermissions' && this.rolesState.kind !== 'loading') {
      this.refreshRolesAndPermissions(false);
    }
    if (item.page === 'indexSecurity' && this.indexSecurityState.kind !== 'loading') {
      this.refreshIndexSecurity(false);
    }
    if (item.page === 'indexSecurity' && this.subjectsState.kind === 'idle') {
      this.refreshSubjects(false);
    }
    if (item.page === 'indexSecurity' && this.groupsState.kind === 'idle') {
      this.refreshGroups(false);
    }
    if (item.page === 'indexSecurity' && this.rolesState.kind === 'idle') {
      this.refreshRolesAndPermissions(false);
    }
    if (item.page === 'documentServerPermissionPolicy' && this.documentServerPolicyState.kind === 'idle') {
      this.documentServerPolicyState = {
        kind: 'unavailable',
        message: 'Enter a document-store domain id and load its policy.'
      };
    }
    if (item.page === 'documentServerPermissionPolicy' && this.subjectsState.kind === 'idle') {
      this.refreshSubjects(false);
    }
    if (item.page === 'documentServerPermissionPolicy' && this.groupsState.kind === 'idle') {
      this.refreshGroups(false);
    }
    if (item.page === 'documentServerPermissionPolicy' && this.rolesState.kind === 'idle') {
      this.refreshRolesAndPermissions(false);
    }
    if (item.page === 'pipelineAdministration' && this.pipelineState.kind !== 'loading') {
      this.refreshPipeline(false);
    }
    if (item.page === 'pipelineAdministration' && this.indexLifecycleState.kind === 'idle') {
      this.refreshIndexes(false);
    }
    if (item.page === 'keyAdministration' && this.keyState.kind !== 'loading') {
      this.refreshKeys(false);
    }
    if (item.page === 'keyAdministration' && this.subjectsState.kind === 'idle') {
      this.refreshSubjects(false);
    }
    if (item.page === 'apiKeyLifecycle' && this.apiKeyState.kind !== 'loading') {
      this.refreshApiKeys(false);
    }
    if (item.page === 'apiKeyLifecycle' && this.subjectsState.kind === 'idle') {
      this.refreshSubjects(false);
    }
    if (item.page === 'externalIdentityAdministration' && this.externalIdentityState.kind !== 'loading') {
      this.refreshExternalIdentity(false);
    }
    if (item.page === 'externalIdentityAdministration' && this.subjectsState.kind === 'idle') {
      this.refreshSubjects(false);
    }
    if (item.page === 'auditAdministration' && this.auditState.kind !== 'loading') {
      this.refreshAudit(false);
    }
    if (item.page === 'sessionAdministration' && this.sessionAdministrationState.kind !== 'loading') {
      this.refreshBrowserSessions(false);
    }
    if ((item.page === 'sessionAdministration' || item.page === 'recoveryAdministration')
        && this.subjectsState.kind === 'idle') {
      this.refreshSubjects(false);
    }
    if (item.page === 'recoveryAdministration' && this.recoveryAdministrationState.kind === 'idle') {
      this.recoveryAdministrationState = {
        kind: 'unavailable',
        message: 'Load a subject recovery state before performing recovery administration.'
      };
    }
  }

  protected navigationGroupLabel(group: AdminConsoleNavigationGroup, language: UiLanguage): string {
    return translate(navigationGroupTranslationKey(group.label), language);
  }

  protected navigationItemLabel(item: AdminConsoleNavigationItem, language: UiLanguage): string {
    return translate(navigationItemTranslationKey(item.id), language);
  }

  protected navigationItemSummary(item: AdminConsoleNavigationItem, language: UiLanguage): string {
    return translate(navigationSummaryTranslationKey(item.id), language);
  }

  private navigationGroupContainsSelectedItem(group: AdminConsoleNavigationGroup): boolean {
    return group.items.some((item: AdminConsoleNavigationItem) => item.id === this.selectedItem.id);
  }

  private expandNavigationGroupForItem(selectedItem: AdminConsoleNavigationItem): void {
    const group = adminConsoleNavigationGroups.find((candidate: AdminConsoleNavigationGroup) =>
      candidate.items.some((item: AdminConsoleNavigationItem) => item.id === selectedItem.id)
    );
    if (!group) {
      return;
    }
    this.expandedNavigationGroups = {
      ...this.expandedNavigationGroups,
      [group.label]: true
    };
  }

  protected adminConsoleAvailable(state: FrontendSessionState): boolean {
    return state.kind === 'authenticated' && state.adminCapabilities.adminConsole;
  }

  protected navigationItemAvailable(
    item: AdminConsoleNavigationItem,
    state: FrontendSessionState
  ): boolean {
    return state.kind === 'authenticated' && state.adminCapabilities[item.capability] === true;
  }

  protected selectedNavigationItemAvailable(state: FrontendSessionState): boolean {
    return this.navigationItemAvailable(this.selectedItem, state);
  }

  protected indexLifecycleSelected(): boolean {
    return this.selectedItem.page === 'indexLifecycle';
  }

  protected metaindexAdministrationSelected(): boolean {
    return this.selectedItem.page === 'metaindexAdministration';
  }

  protected operationsSelected(): boolean {
    return this.selectedItem.page === 'operations';
  }

  protected authStatusSelected(): boolean {
    return this.selectedItem.page === 'authStatus';
  }

  protected subjectsSelected(): boolean {
    return this.selectedItem.page === 'subjects';
  }

  protected groupsSelected(): boolean {
    return this.selectedItem.page === 'groups';
  }

  protected rolesPermissionsSelected(): boolean {
    return this.selectedItem.page === 'rolesPermissions';
  }

  protected sessionAssuranceSelected(): boolean {
    return this.selectedItem.page === 'sessionAssurance';
  }

  protected sessionAdministrationSelected(): boolean {
    return this.selectedItem.page === 'sessionAdministration';
  }

  protected recoveryAdministrationSelected(): boolean {
    return this.selectedItem.page === 'recoveryAdministration';
  }

  protected indexSecuritySelected(): boolean {
    return this.selectedItem.page === 'indexSecurity';
  }

  protected documentServerPermissionPolicySelected(): boolean {
    return this.selectedItem.page === 'documentServerPermissionPolicy';
  }

  protected pipelineAdministrationSelected(): boolean {
    return this.selectedItem.page === 'pipelineAdministration';
  }

  protected keyAdministrationSelected(): boolean {
    return this.selectedItem.page === 'keyAdministration';
  }

  protected apiKeyLifecycleSelected(): boolean {
    return this.selectedItem.page === 'apiKeyLifecycle';
  }

  protected externalIdentityAdministrationSelected(): boolean {
    return this.selectedItem.page === 'externalIdentityAdministration';
  }

  protected auditAdministrationSelected(): boolean {
    return this.selectedItem.page === 'auditAdministration';
  }

  protected accountSecuritySelected(): boolean {
    return this.selectedItem.page === 'accountSecurity';
  }

  protected safePipelineDisplay(value: string): string {
    return containsSensitivePipelineDisplayText(value) ? '[redacted]' : value;
  }

  protected safePipelineDisplayList(values: readonly string[]): string {
    return values.map((value: string) => this.safePipelineDisplay(value)).join(', ');
  }

  protected pipelineTemplateOptionLabel(template: PipelineTemplateSummary): string {
    const displayName = this.safePipelineDisplay(template.displayName);
    const templateId = this.safePipelineDisplay(template.templateId);
    return displayName === templateId
      ? `${templateId} (${template.state}, v${template.version})`
      : `${displayName} - ${templateId} (${template.state}, v${template.version})`;
  }

  protected selectPipelineBindingTemplate(templateId: string): void {
    if (this.pipelineState.kind !== 'ready') {
      this.pipelineBindTemplateId = templateId;
      return;
    }
    const selected = this.pipelineState.templates.find((template) => template.templateId === templateId);
    if (!selected) {
      this.pipelineBindTemplateId = templateId;
      return;
    }
    this.pipelineBindTemplateId = selected.templateId;
    this.pipelineBindVersion = selected.version;
    this.pipelineBindFingerprint = selected.descriptorFingerprint;
  }

  protected safeAuditDisplay(value: string): string {
    return containsSensitiveAuditDisplayText(value) ? '[redacted]' : value;
  }

  protected safeKeyDisplay(value: string): string {
    return containsSensitiveKeyDisplayText(value) ? '[redacted]' : value;
  }

  protected safeKeyDisplayList(values: readonly string[]): string {
    return values.map((value: string) => this.safeKeyDisplay(value)).join(', ');
  }

  protected safeApiKeyDisplay(value: string): string {
    return containsSensitiveApiKeyDisplayText(value) ? '[redacted]' : value;
  }

  protected safeExternalIdentityDisplay(value: string): string {
    return containsSensitiveExternalIdentityDisplayText(value) ? '[redacted]' : value;
  }

  protected safeDocumentServerPolicyDisplay(value: string): string {
    return containsSensitiveDocumentServerPolicyDisplayText(value) ? '[redacted]' : value;
  }

  protected documentServerGrantPermissionSelected(permission: DocumentServerPermissionName): boolean {
    return this.documentServerGrantPermissions.includes(permission);
  }

  protected setDocumentServerGrantPermission(permission: DocumentServerPermissionName, selected: boolean): void {
    if (selected) {
      if (!this.documentServerGrantPermissions.includes(permission)) {
        this.documentServerGrantPermissions = documentServerPermissionNames.filter((current) =>
          current === permission || this.documentServerGrantPermissions.includes(current)
        );
      }
      return;
    }
    this.documentServerGrantPermissions = this.documentServerGrantPermissions.filter((current) => current !== permission);
  }

  protected loadDocumentServerPermissionPolicy(): void {
    const domainId = boundedInput(this.documentServerPolicyDomainId, 64);
    if (!domainId || !this.backendApi || this.operationLoading === 'documentServerPolicyRefresh') {
      this.documentServerPolicyState = {
        kind: 'unavailable',
        message: 'A bounded document-store domain id is required.'
      };
      return;
    }
    this.documentServerPolicyDomainId = domainId;
    this.documentServerPolicyState = { kind: 'loading' };
    this.operationLoading = 'documentServerPolicyRefresh';
    this.backendApi.readDocumentServerPermissionPolicy(domainId).subscribe((result) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        const notice = noticeFromError(result.error);
        this.documentServerPolicyState = {
          kind: 'unavailable',
          message: notice.message,
          reference: notice.reference
        };
        this.operationNotice = notice;
        this.requestViewRender();
        return;
      }
      this.applyDocumentServerPermissionPolicy(result.body);
      this.operationNotice = {
        kind: 'success',
        message: 'Document-server permission policy loaded.',
        reference: result.body.requestId
      };
      this.requestViewRender();
    });
  }

  protected addDocumentServerPolicyGrant(): void {
    const principalId = boundedInput(this.documentServerGrantPrincipalId, 128);
    if (!principalId || this.documentServerGrantPermissions.length === 0) {
      this.operationNotice = {
        kind: 'error',
        message: 'A principal and at least one permission are required.'
      };
      return;
    }
    const grant: DocumentServerPermissionGrant = {
      principalType: this.documentServerGrantPrincipalType,
      principalId,
      enabled: true,
      permissions: documentServerPermissionNames.filter((permission) =>
        this.documentServerGrantPermissions.includes(permission)
      )
    };
    const remaining = this.documentServerPolicyGrants.filter((current) =>
      current.principalType !== grant.principalType || current.principalId !== grant.principalId
    );
    this.documentServerPolicyGrants = [...remaining, grant];
    this.documentServerGrantPrincipalId = '';
    this.documentServerGrantPermissions = [];
    this.operationNotice = {
      kind: 'success',
      message: 'Grant staged for review.'
    };
  }

  protected removeDocumentServerPolicyGrant(index: number): void {
    if (index < 0 || index >= this.documentServerPolicyGrants.length) {
      return;
    }
    this.documentServerPolicyGrants = this.documentServerPolicyGrants.filter((_, currentIndex) => currentIndex !== index);
  }

  protected saveDocumentServerPermissionPolicy(): void {
    const request = this.documentServerPermissionPolicyRequest();
    if (!request || !this.backendApi || this.operationLoading === 'documentServerPolicyMutation') {
      this.operationNotice = {
        kind: 'error',
        message: 'A bounded document-store domain id and at least one grant are required.'
      };
      return;
    }
    const domainId = boundedInput(this.documentServerPolicyDomainId, 64);
    if (!domainId) {
      this.operationNotice = {
        kind: 'error',
        message: 'A bounded document-store domain id is required.'
      };
      return;
    }
    this.operationLoading = 'documentServerPolicyMutation';
    this.backendApi.updateDocumentServerPermissionPolicy(domainId, request).subscribe((result) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        this.requestViewRender();
        return;
      }
      this.applyDocumentServerPermissionPolicy(result.body);
      this.operationNotice = {
        kind: 'success',
        message: 'Document-server permission policy saved.',
        reference: result.body.requestId
      };
      this.requestViewRender();
    });
  }

  protected subjectOptionLabel(subject: SubjectSummary): string {
    return subject.displayName === subject.subjectId
      ? subject.subjectId
      : `${subject.displayName} - ${subject.subjectId}`;
  }

  protected groupOptionLabel(group: GroupSummary): string {
    return group.displayName === group.groupId
      ? group.groupId
      : `${group.displayName} - ${group.groupId}`;
  }

  protected roleOptionLabel(role: RoleSummary): string {
    return role.displayName === role.roleId
      ? role.roleId
      : `${role.displayName} - ${role.roleId}`;
  }

  protected keyOptionLabel(key: KeySummary): string {
    const owner = key.ownerSubjectId ? `owner ${this.safeKeyDisplay(key.ownerSubjectId)}` : 'unassigned';
    return `${this.safeKeyDisplay(key.keyReferenceId)} - ${this.safeKeyDisplay(key.providerKind)}, ${owner}`;
  }

  protected apiKeyOptionLabel(apiKey: ApiKeySummary): string {
    return `${this.safeApiKeyDisplay(apiKey.credentialId)} - ${this.safeApiKeyDisplay(apiKey.subjectId)}, ${apiKey.status}`;
  }

  protected externalProviderIds(): readonly string[] {
    if (this.externalIdentityState.kind !== 'ready') {
      return [];
    }
    const ids = new Set<string>();
    for (const binding of this.externalIdentityState.bindings) {
      ids.add(binding.providerId);
    }
    for (const policy of this.externalIdentityState.policies) {
      ids.add(policy.providerId);
    }
    for (const enrollment of this.externalIdentityState.enrollments) {
      ids.add(enrollment.providerId);
    }
    return [...ids].sort();
  }

  protected refreshIndexList(): void {
    this.refreshIndexes(true);
  }

  protected refreshOperationsList(): void {
    this.refreshOperations(true);
  }

  protected selectOperationsRequest(requestId: string): void {
    this.selectedOperationsRequestId = this.selectedOperationsRequestId === requestId ? '' : requestId;
  }

  protected selectedOperationsRequest(): ActiveRequestSummary | undefined {
    if (this.operationsState.kind !== 'ready' || this.selectedOperationsRequestId.length === 0) {
      return undefined;
    }
    return this.operationsState.activeRequests.find(
      (request: ActiveRequestSummary) => request.requestId === this.selectedOperationsRequestId
    );
  }

  protected reviewActiveRequestCancellation(requestId: string): void {
    const targetRequestId = boundedInput(requestId, 64);
    if (!targetRequestId || this.operationLoading === 'activeRequestCancel') {
      this.operationNotice = formErrorNotice('active request cancellation');
      return;
    }
    this.activeRequestCancellationReview = {
      requestId: targetRequestId
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review active request cancellation before confirming.'
    };
  }

  protected cancelActiveRequestCancellationReview(): void {
    this.activeRequestCancellationReview = undefined;
  }

  protected confirmActiveRequestCancellation(): void {
    const review = this.activeRequestCancellationReview;
    if (!review || !this.backendApi) {
      this.operationNotice = formErrorNotice('active request cancellation');
      return;
    }
    this.operationLoading = 'activeRequestCancel';
    this.backendApi.cancelActiveRequest({ requestId: review.requestId }).subscribe((result) => {
      this.operationLoading = undefined;
      this.activeRequestCancellationReview = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.operationNotice = {
        kind: 'success',
        message: `Cancellation probe returned ${result.body.status}: ${result.body.reason}.`,
        reference: `Correlation ${result.body.correlationId}`
      };
      this.refreshOperations(false);
    }).add(() => this.requestViewRender());
  }

  protected refreshSubjectList(): void {
    this.refreshSubjects(true);
  }

  protected refreshGroupList(): void {
    this.refreshGroups(true);
  }

  protected refreshRoleList(): void {
    this.refreshRolesAndPermissions(true);
  }

  protected refreshIndexSecurityList(): void {
    this.refreshIndexSecurity(true);
  }

  protected refreshPipelineList(): void {
    this.refreshPipeline(true);
  }

  protected refreshKeyList(): void {
    this.refreshKeys(true);
  }

  protected refreshApiKeyList(): void {
    this.refreshApiKeys(true);
  }

  protected refreshExternalIdentityList(): void {
    this.refreshExternalIdentity(true);
  }

  protected refreshAuditList(): void {
    this.auditOffset = 0;
    this.refreshAudit(true);
  }

  protected updateAuditLimit(limit: number): void {
    this.auditLimit = limit;
    this.auditOffset = 0;
    this.refreshAudit(true);
  }

  protected newerAuditPage(): void {
    if (this.auditState.kind !== 'ready' || !this.auditState.hasNewer) {
      return;
    }
    this.auditOffset = Math.max(0, this.auditOffset - this.auditLimit);
    this.refreshAudit(true);
  }

  protected olderAuditPage(): void {
    if (this.auditState.kind !== 'ready' || !this.auditState.hasOlder) {
      return;
    }
    this.auditOffset = this.auditOffset + this.auditLimit;
    this.refreshAudit(true);
  }

  protected refreshSessionAdministrationList(): void {
    this.refreshBrowserSessions(true);
  }

  protected refreshRecoveryState(): void {
    const subjectId = boundedInput(this.recoveryStateSubjectId || this.recoverySubjectId, 64);
    if (!subjectId || !this.backendApi) {
      this.operationNotice = formErrorNotice('recovery subject id');
      return;
    }
    this.clearOperationState();
    this.clearOneTimeRecoverySecret();
    this.operationLoading = 'recoveryRefresh';
    this.recoveryAdministrationState = {
      kind: 'loading'
    };
    this.backendApi.subjectRecoveryState(subjectId).subscribe((result: ApiResult<RecoveryAdministrationResponse>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        const notice = noticeFromError(result.error);
        this.recoveryAdministrationState = {
          kind: 'unavailable',
          message: notice.message,
          reference: notice.reference
        };
        return;
      }
      this.recoverySubjectId = subjectId;
      this.recoveryStateSubjectId = subjectId;
      this.recoveryAdministrationState = {
        kind: 'ready',
        result: result.body
      };
    }).add(() => this.requestViewRender());
  }

  protected selectBrowserSession(sessionId: string): void {
    this.selectedBrowserSessionId = this.selectedBrowserSessionId === sessionId ? '' : sessionId;
  }

  protected selectedBrowserSession(): BrowserSessionSummary | undefined {
    if (this.sessionAdministrationState.kind !== 'ready' || this.selectedBrowserSessionId.length === 0) {
      return undefined;
    }
    return this.sessionAdministrationState.sessions.find(
      (session: BrowserSessionSummary) => session.sessionId === this.selectedBrowserSessionId
    );
  }

  protected browserSessionSelected(sessionId: string): boolean {
    return this.selectedBrowserSessionId === sessionId;
  }

  protected sessionAdministrationBusy(): boolean {
    return this.sessionAdministrationState.kind === 'loading' || this.sessionMutationPending;
  }

  protected reviewBrowserSessionInvalidation(
    sessionId = this.sessionInvalidationSessionId,
    trigger?: EventTarget | null
  ): void {
    if (this.sessionAdministrationBusy()) {
      return;
    }
    const targetSessionId = boundedInput(sessionId, 64);
    if (!targetSessionId) {
      this.operationNotice = formErrorNotice('browser session invalidation');
      return;
    }
    this.openSessionReview({
      operation: 'invalidateSession',
      sessionId: targetSessionId
    }, trigger);
    this.operationNotice = {
      kind: 'success',
      message: 'Review browser-session invalidation before confirming.'
    };
  }

  protected reviewSubjectSessionInvalidation(trigger?: EventTarget | null): void {
    if (this.sessionAdministrationBusy()) {
      return;
    }
    const subjectId = boundedInput(this.sessionInvalidationSubjectId, 64);
    if (!subjectId) {
      this.operationNotice = formErrorNotice('subject session invalidation');
      return;
    }
    this.openSessionReview({
      operation: 'invalidateSubject',
      subjectId
    }, trigger);
    this.operationNotice = {
      kind: 'success',
      message: 'Review subject browser-session invalidation before confirming.'
    };
  }

  protected cancelSessionOperationReview(fallback?: HTMLElement): void {
    if (this.sessionMutationPending) {
      return;
    }
    const trigger = this.sessionReviewTrigger;
    this.sessionOperationReview = undefined;
    this.sessionReviewTrigger = undefined;
    this.operationNotice = undefined;
    (trigger?.isConnected ? trigger : fallback)?.focus();
  }

  protected confirmSessionOperation(focusTarget?: HTMLElement): void {
    if (this.sessionAdministrationBusy()) {
      return;
    }
    const review = this.sessionOperationReview;
    if (!review || !this.backendApi) {
      this.operationNotice = formErrorNotice('browser session operation');
      return;
    }
    const call = review.operation === 'invalidateSession'
      ? this.backendApi.invalidateBrowserSession({ sessionId: review.sessionId ?? '' })
      : this.backendApi.invalidateSubjectBrowserSessions({ subjectId: review.subjectId ?? '' });
    this.sessionMutationPending = true;
    this.operationLoading = 'sessionMutation';
    this.sessionReviewTrigger = undefined;
    focusTarget?.focus();
    call.subscribe((result: ApiResult<BrowserSessionMutationResponse>) => {
      this.sessionMutationPending = false;
      if (this.operationLoading === 'sessionMutation') {
        this.operationLoading = undefined;
      }
      this.sessionOperationReview = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.operationNotice = {
        kind: result.body.status === 'SUCCESS' ? 'success' : 'error',
        message: `Browser-session operation returned ${result.body.reason}.`,
        reference: `Affected ${result.body.affectedCount}; correlation ${result.body.correlationId}`
      };
      this.refreshBrowserSessions(false);
    }).add(() => this.requestViewRender());
  }

  private openSessionReview(review: SessionOperationReview, trigger?: EventTarget | null): void {
    this.sessionReviewTrigger = trigger && trigger instanceof HTMLButtonElement ? trigger : undefined;
    this.sessionOperationReview = review;
    if (this.sessionReviewTrigger) {
      this.sessionReviewHeading?.focus();
    }
  }

  protected reviewRecoveryContactUpdate(): void {
    const subjectId = boundedInput(this.recoverySubjectId, 64);
    const contactValue = optionalBoundedInput(this.recoveryContactValue, 254);
    if (!subjectId || (!this.recoveryClearContact && !contactValue)) {
      this.operationNotice = formErrorNotice('recovery contact update');
      return;
    }
    this.clearOneTimeRecoverySecret();
    this.recoveryOperationReview = {
      operation: 'updateContact',
      subjectId,
      contactValue,
      clearContact: this.recoveryClearContact
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review recovery contact update before confirming.'
    };
  }

  protected reviewRecoveryIssue(): void {
    const subjectId = boundedInput(this.recoverySubjectId, 64);
    if (!subjectId
        || !validPositiveInteger(this.recoveryIssueValidityMinutes)
        || this.recoveryIssueValidityMinutes > 60) {
      this.operationNotice = formErrorNotice('recovery issue request');
      return;
    }
    this.clearOneTimeRecoverySecret();
    this.recoveryOperationReview = {
      operation: 'issueRecovery',
      subjectId,
      validityMinutes: this.recoveryIssueValidityMinutes,
      requireTotpRebind: this.recoveryIssueRequireTotpRebind
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review recovery secret issuance before confirming.'
    };
  }

  protected reviewRecoveryInvalidation(): void {
    const subjectId = boundedInput(this.recoverySubjectId, 64);
    if (!subjectId) {
      this.operationNotice = formErrorNotice('recovery invalidation');
      return;
    }
    this.clearOneTimeRecoverySecret();
    this.recoveryOperationReview = {
      operation: 'invalidateRecovery',
      subjectId
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review recovery invalidation before confirming.'
    };
  }

  protected cancelRecoveryOperationReview(): void {
    this.recoveryOperationReview = undefined;
  }

  protected confirmRecoveryOperation(): void {
    const review = this.recoveryOperationReview;
    if (!review || !this.backendApi) {
      this.operationNotice = formErrorNotice('recovery operation');
      return;
    }
    this.operationLoading = 'recoveryMutation';
    this.recoveryOperationCall(review).subscribe((result: ApiResult<RecoveryAdministrationResponse | RecoveryIssueResponse>) => {
      this.operationLoading = undefined;
      this.recoveryOperationReview = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.recoveryAdministrationState = {
        kind: 'ready',
        result: result.body,
        oneTimeIssue: 'recoverySecret' in result.body ? result.body : undefined
      };
      this.operationNotice = {
        kind: 'success',
        message: 'Recovery administration operation completed.'
      };
    }).add(() => this.requestViewRender());
  }

  protected selectExternalBinding(mappingId: string): void {
    this.selectedExternalBindingId = this.selectedExternalBindingId === mappingId ? '' : mappingId;
  }

  protected selectedExternalBinding(): ExternalBindingSummary | undefined {
    if (this.externalIdentityState.kind !== 'ready' || this.selectedExternalBindingId.length === 0) {
      return undefined;
    }
    return this.externalIdentityState.bindings.find(
      (binding: ExternalBindingSummary) => binding.mappingId === this.selectedExternalBindingId
    );
  }

  protected externalBindingSelected(mappingId: string): boolean {
    return this.selectedExternalBindingId === mappingId;
  }

  protected selectExternalPolicy(policyId: string): void {
    this.selectedExternalPolicyId = this.selectedExternalPolicyId === policyId ? '' : policyId;
  }

  protected selectedExternalPolicy(): ExternalEnrollmentPolicySummary | undefined {
    if (this.externalIdentityState.kind !== 'ready' || this.selectedExternalPolicyId.length === 0) {
      return undefined;
    }
    return this.externalIdentityState.policies.find(
      (policy: ExternalEnrollmentPolicySummary) => policy.policyId === this.selectedExternalPolicyId
    );
  }

  protected externalPolicySelected(policyId: string): boolean {
    return this.selectedExternalPolicyId === policyId;
  }

  protected selectExternalEnrollment(enrollmentId: string): void {
    this.selectedExternalEnrollmentId = this.selectedExternalEnrollmentId === enrollmentId ? '' : enrollmentId;
  }

  protected selectedExternalEnrollment(): PendingExternalEnrollmentSummary | undefined {
    if (this.externalIdentityState.kind !== 'ready' || this.selectedExternalEnrollmentId.length === 0) {
      return undefined;
    }
    return this.externalIdentityState.enrollments.find(
      (enrollment: PendingExternalEnrollmentSummary) => enrollment.enrollmentId === this.selectedExternalEnrollmentId
    );
  }

  protected externalEnrollmentSelected(enrollmentId: string): boolean {
    return this.selectedExternalEnrollmentId === enrollmentId;
  }

  protected selectAuditEvent(event: AuditEventSummary): void {
    const key = auditEventKey(event);
    this.selectedAuditEventKey = this.selectedAuditEventKey === key ? '' : key;
  }

  protected selectedAuditEvent(): AuditEventSummary | undefined {
    if (this.auditState.kind !== 'ready' || this.selectedAuditEventKey.length === 0) {
      return undefined;
    }
    return this.auditState.events.find((event: AuditEventSummary) => auditEventKey(event) === this.selectedAuditEventKey);
  }

  protected auditEventSelected(event: AuditEventSummary): boolean {
    return this.selectedAuditEventKey === auditEventKey(event);
  }

  protected selectKeyProvider(providerKind: string): void {
    this.selectedKeyProviderKind = this.selectedKeyProviderKind === providerKind ? '' : providerKind;
  }

  protected selectedKeyProvider(): KeyProviderSummary | undefined {
    if (this.keyState.kind !== 'ready' || this.selectedKeyProviderKind.length === 0) {
      return undefined;
    }
    return this.keyState.providers.find(
      (provider: KeyProviderSummary) => provider.providerKind === this.selectedKeyProviderKind
    );
  }

  protected keyProviderSelected(providerKind: string): boolean {
    return this.selectedKeyProviderKind === providerKind;
  }

  protected selectKey(keyReferenceId: string): void {
    this.selectedKeyReferenceId = this.selectedKeyReferenceId === keyReferenceId ? '' : keyReferenceId;
  }

  protected selectedKey(): KeySummary | undefined {
    if (this.keyState.kind !== 'ready' || this.selectedKeyReferenceId.length === 0) {
      return undefined;
    }
    return [...this.keyState.adminKeys, ...this.keyState.ownKeys].find(
      (key: KeySummary) => key.keyReferenceId === this.selectedKeyReferenceId
    );
  }

  protected keySelected(keyReferenceId: string): boolean {
    return this.selectedKeyReferenceId === keyReferenceId;
  }

  protected selectApiKey(credentialId: string): void {
    this.selectedApiKeyCredentialId = this.selectedApiKeyCredentialId === credentialId ? '' : credentialId;
  }

  protected selectedApiKey(): ApiKeySummary | undefined {
    if (this.apiKeyState.kind !== 'ready' || this.selectedApiKeyCredentialId.length === 0) {
      return undefined;
    }
    return this.apiKeyState.apiKeys.find(
      (apiKey: ApiKeySummary) => apiKey.credentialId === this.selectedApiKeyCredentialId
    );
  }

  protected apiKeySelected(credentialId: string): boolean {
    return this.selectedApiKeyCredentialId === credentialId;
  }

  protected reviewApiKeyIssue(): void {
    const subjectId = safeApiKeyLifecycleInput(this.apiKeyIssueSubjectId, 64);
    const verificationSecretRef = safeApiKeyLifecycleInput(this.apiKeyIssueVerificationSecretRef, 64);
    const notBefore = optionalBoundedInput(this.apiKeyIssueNotBefore, 40);
    const notAfter = optionalBoundedInput(this.apiKeyIssueNotAfter, 40);
    if (!subjectId
        || !verificationSecretRef
        || this.operationLoading === 'apiKeyMutation') {
      this.operationNotice = formErrorNotice('API-key issuance');
      return;
    }
    this.clearOneTimeApiKeySecret();
    this.apiKeyOperationReview = {
      operation: 'issue',
      subjectId,
      verificationSecretRef,
      notBefore,
      notAfter
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review API-key issuance before confirming.'
    };
  }

  protected reviewApiKeyDisable(credentialId = this.apiKeyDisableCredentialId): void {
    const targetCredentialId = safeApiKeyLifecycleInput(credentialId, 96);
    if (!targetCredentialId || this.operationLoading === 'apiKeyMutation') {
      this.operationNotice = formErrorNotice('API-key disable');
      return;
    }
    this.clearOneTimeApiKeySecret();
    this.apiKeyOperationReview = {
      operation: 'disable',
      credentialId: targetCredentialId
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review API-key disable before confirming.'
    };
  }

  protected cancelApiKeyReview(): void {
    this.apiKeyOperationReview = undefined;
  }

  protected confirmApiKeyOperation(): void {
    if (!this.apiKeyOperationReview || !this.backendApi || this.operationLoading === 'apiKeyMutation') {
      return;
    }
    const review = this.apiKeyOperationReview;
    this.operationLoading = 'apiKeyMutation';
    this.operationNotice = undefined;
    const request$: Observable<ApiResult<ApiKeyIssueResponse | SecurityMutationResponse>> = review.operation === 'issue'
      ? this.backendApi.issueApiKey({
        subjectId: review.subjectId ?? '',
        verificationSecretRef: review.verificationSecretRef ?? '',
        ...(review.notBefore ? { notBefore: review.notBefore } : {}),
        ...(review.notAfter ? { notAfter: review.notAfter } : {})
      })
      : this.backendApi.disableApiKey({ credentialId: review.credentialId ?? '' });
    request$.subscribe((result) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.apiKeyOperationReview = undefined;
      if (review.operation === 'issue') {
        const body = result.body as ApiKeyIssueResponse;
        this.operationNotice = { kind: 'success', message: 'API-key credential issued.' };
        this.apiKeyState = {
          kind: 'ready',
          apiKeys: this.replaceApiKeyInState(body.apiKey),
          oneTimeSecret: body.oneTimeSecret,
          issuedApiKey: body.apiKey
        };
        this.apiKeyIssueSubjectId = '';
        this.apiKeyIssueVerificationSecretRef = '';
        this.apiKeyIssueNotBefore = '';
        this.apiKeyIssueNotAfter = '';
      } else {
        this.operationNotice = { kind: 'success', message: 'API-key credential disabled.' };
        this.apiKeyDisableCredentialId = '';
        this.refreshApiKeys(false);
      }
    }).add(() => this.requestViewRender());
  }

  protected reviewExternalBinding(operation: 'createBinding' | 'updateBinding' | 'disableBinding'): void {
    const mappingId = optionalSafeExternalIdentityInput(this.externalBindingMappingId, 64);
    const subjectId = safeExternalIdentityInput(this.externalBindingSubjectId, 64);
    const providerId = safeExternalIdentityInput(this.externalBindingProviderId, 64);
    const fingerprint = safeExternalIdentityFingerprint(this.externalBindingCertificateFingerprint);
    const evidenceKindId = safeExternalIdentityInput(this.externalBindingEvidenceKindId, 128);
    const evidenceSchemaId = safeExternalIdentityInput(this.externalBindingEvidenceSchemaId, 128);
    if ((operation !== 'createBinding' && !mappingId)
        || operation !== 'disableBinding' && (!subjectId || !providerId || !fingerprint || !evidenceKindId || !evidenceSchemaId)
        || this.operationLoading === 'externalIdentityMutation') {
      this.operationNotice = formErrorNotice('external identity binding');
      return;
    }
    this.externalIdentityOperationReview = {
      operation,
      mappingId,
      subjectId,
      providerId,
      certificateFingerprintSha256: fingerprint,
      evidenceKindId,
      evidenceSchemaId
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review the external identity binding operation before confirming.'
    };
  }

  protected reviewExternalPolicy(operation: 'createPolicy' | 'updatePolicy' | 'disablePolicy'): void {
    const policyId = safeExternalIdentityInput(this.externalPolicyId, 64);
    const providerId = safeExternalIdentityInput(this.externalPolicyProviderId, 64);
    const providerKindId = safeExternalIdentityInput(this.externalPolicyProviderKindId, 128);
    const evidenceKindId = safeExternalIdentityInput(this.externalPolicyEvidenceKindId, 128);
    const evidenceSchemaId = safeExternalIdentityInput(this.externalPolicyEvidenceSchemaId, 128);
    if (!policyId
        || operation !== 'disablePolicy' && (!providerId || !providerKindId || !evidenceKindId || !evidenceSchemaId)
        || this.operationLoading === 'externalIdentityMutation') {
      this.operationNotice = formErrorNotice('external enrollment policy');
      return;
    }
    this.externalIdentityOperationReview = {
      operation,
      policyId,
      providerId,
      evidenceKindId,
      evidenceSchemaId,
      mode: this.externalPolicyMode
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review the external enrollment policy operation before confirming.'
    };
  }

  protected reviewExternalEnrollmentDecision(
    operation: 'approveEnrollment' | 'rejectEnrollment' | 'expireEnrollment'
  ): void {
    const enrollmentId = safeExternalIdentityInput(this.externalEnrollmentDecisionId, 96);
    const subjectId = optionalSafeExternalIdentityInput(this.externalEnrollmentDecisionSubjectId, 64);
    if (!enrollmentId
        || operation === 'approveEnrollment' && !subjectId
        || this.operationLoading === 'externalIdentityMutation') {
      this.operationNotice = formErrorNotice('external enrollment decision');
      return;
    }
    this.externalIdentityOperationReview = {
      operation,
      enrollmentId,
      subjectId
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review the external enrollment decision before confirming.'
    };
  }

  protected reviewExternalEnrollmentSimulation(): void {
    const providerId = safeExternalIdentityInput(this.externalSimulationProviderId, 64);
    const fingerprint = safeExternalIdentityFingerprint(this.externalSimulationCertificateFingerprint);
    const evidenceKindId = safeExternalIdentityInput(this.externalSimulationEvidenceKindId, 128);
    const evidenceSchemaId = safeExternalIdentityInput(this.externalSimulationEvidenceSchemaId, 128);
    if (!providerId
        || !fingerprint
        || !evidenceKindId
        || !evidenceSchemaId
        || this.operationLoading === 'externalIdentityMutation') {
      this.operationNotice = formErrorNotice('external enrollment simulation');
      return;
    }
    this.externalIdentityOperationReview = {
      operation: 'simulateEnrollment',
      providerId,
      certificateFingerprintSha256: fingerprint,
      evidenceKindId,
      evidenceSchemaId
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review the external enrollment simulation before confirming.'
    };
  }

  protected cancelExternalIdentityReview(): void {
    this.externalIdentityOperationReview = undefined;
    this.operationNotice = {
      kind: 'success',
      message: 'External identity operation review was cancelled.'
    };
  }

  protected confirmExternalIdentityOperation(): void {
    if (!this.externalIdentityOperationReview
        || !this.backendApi
        || this.operationLoading === 'externalIdentityMutation') {
      this.operationNotice = formErrorNotice('external identity operation review');
      return;
    }
    const review = this.externalIdentityOperationReview;
    this.operationLoading = 'externalIdentityMutation';
    this.externalIdentityOperationCall(review).subscribe((result) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.externalIdentityOperationReview = undefined;
      this.applyExternalIdentityOperationResult(result.body);
      this.clearExternalIdentityForms();
      this.operationNotice = {
        kind: 'success',
        message: 'External identity administration operation completed.'
      };
    }).add(() => this.requestViewRender());
  }

  protected reviewKeyGeneration(): void {
    const ownerSubjectId = boundedInput(this.keyGenerateOwnerSubjectId, 64);
    const keyReferenceId = boundedInput(this.keyGenerateReferenceId, 64);
    const providerKind = boundedInput(this.keyGenerateProviderKind, 32);
    const algorithmId = boundedInput(this.keyGenerateAlgorithmId, 64);
    if (!ownerSubjectId || !keyReferenceId || !providerKind || !algorithmId || this.operationLoading === 'keyMutation') {
      this.operationNotice = formErrorNotice('key generation');
      return;
    }
    this.keyOperationReview = {
      operation: 'generate',
      ownerSubjectId,
      keyReferenceId,
      providerKind,
      algorithmId
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review provider-backed key generation before confirming.'
    };
  }

  protected reviewKeyImport(): void {
    const filename = boundedInput(this.keyImportFilename, 128);
    const ownerSubjectId = boundedInput(this.keyImportOwnerSubjectId, 64);
    const keyReferenceId = boundedInput(this.keyImportReferenceId, 64);
    const providerKind = boundedInput(this.keyImportProviderKind, 32);
    const algorithmId = boundedInput(this.keyImportAlgorithmId, 64);
    if (!filename
        || !isSafeMonitoredImportFilename(this.keyImportFilename, filename)
        || !ownerSubjectId
        || !keyReferenceId
        || !providerKind
        || !algorithmId
        || this.operationLoading === 'keyMutation') {
      this.operationNotice = formErrorNotice('monitored key import');
      return;
    }
    this.keyOperationReview = {
      operation: 'import',
      filename,
      ownerSubjectId,
      keyReferenceId,
      providerKind,
      algorithmId
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review monitored filename import before confirming.'
    };
  }

  protected reviewKeyAssignment(): void {
    const keyReferenceId = boundedInput(this.keyAssignReferenceId, 64);
    const ownerSubjectId = boundedInput(this.keyAssignOwnerSubjectId, 64);
    if (!keyReferenceId || !ownerSubjectId || this.operationLoading === 'keyMutation') {
      this.operationNotice = formErrorNotice('key assignment');
      return;
    }
    this.keyOperationReview = {
      operation: 'assign',
      keyReferenceId,
      ownerSubjectId
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review key assignment before confirming.'
    };
  }

  protected reviewOwnKeyRetirement(operation: 'disableOwn' | 'deleteOwn'): void {
    const keyReferenceId = boundedInput(this.keyOwnReferenceId, 64);
    if (!keyReferenceId || this.operationLoading === 'keyMutation') {
      this.operationNotice = formErrorNotice('own-key retirement');
      return;
    }
    this.keyOperationReview = {
      operation,
      keyReferenceId
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review caller-owned key retirement before confirming.'
    };
  }

  protected cancelKeyOperationReview(): void {
    this.keyOperationReview = undefined;
    this.operationNotice = {
      kind: 'success',
      message: 'Key operation review was cancelled.'
    };
  }

  protected confirmKeyOperation(): void {
    if (!this.keyOperationReview || !this.backendApi || this.operationLoading === 'keyMutation') {
      this.operationNotice = formErrorNotice('key operation review');
      return;
    }
    const review = this.keyOperationReview;
    this.operationLoading = 'keyMutation';
    const call = this.keyOperationCall(review);
    call.subscribe((result: ApiResult<SecurityMutationResponse>) => {
      this.operationLoading = undefined;
      this.clearKeySensitiveForms();
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.keyOperationReview = undefined;
      this.operationNotice = {
        kind: 'success',
        message: `Key operation completed. Affected records: ${result.body.affectedCount}.`
      };
      this.refreshKeys(false);
    }).add(() => this.requestViewRender());
  }

  protected loadPipelineTemplate(templateId: string): void {
    const parsedTemplateId = boundedInput(templateId, 64);
    if (!parsedTemplateId || !this.backendApi) {
      this.operationNotice = formErrorNotice('pipeline template');
      return;
    }
    this.operationLoading = 'pipelineRefresh';
    boundedAdminCall(this.backendApi.pipelineTemplate(parsedTemplateId)).subscribe((result: ApiResult<PipelineTemplateDetailResponse>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.pipelineState = pipelineStateWithDetail(this.pipelineState, result.body.template);
      this.pipelineBindTemplateId = result.body.template.templateId;
      this.pipelineBindVersion = result.body.template.version;
      this.pipelineBindFingerprint = result.body.template.descriptorFingerprint;
      this.pipelineSimulationTemplateId = result.body.template.templateId;
      this.operationNotice = {
        kind: 'success',
        message: 'Pipeline template detail is available.'
      };
    }).add(() => this.requestViewRender());
  }

  protected setPipelineTemplateConfirmation(templateId: string, value: string): void {
    this.pipelineTemplateConfirmationById = {
      ...this.pipelineTemplateConfirmationById,
      [templateId]: value
    };
  }

  protected pipelineTemplateConfirmation(templateId: string): string {
    return this.pipelineTemplateConfirmationById[templateId] ?? '';
  }

  protected pipelineTemplateConfirmed(template: PipelineTemplateSummary): boolean {
    return this.pipelineTemplateConfirmationById[template.templateId] === template.templateId;
  }

  protected setPipelineTemplateConfirmed(template: PipelineTemplateSummary, confirmed: boolean): void {
    this.setPipelineTemplateConfirmation(template.templateId, confirmed ? template.templateId : '');
  }

  protected activatePipelineTemplate(template: PipelineTemplateSummary): void {
    this.runPipelineTemplateStateMutation(
      template,
      (backendApi: AdminBackendApiService) => backendApi.activatePipelineTemplate({
        templateId: template.templateId,
        version: template.version
      }),
      'Pipeline template activation completed.'
    );
  }

  protected deprecatePipelineTemplate(template: PipelineTemplateSummary): void {
    this.runPipelineTemplateStateMutation(
      template,
      (backendApi: AdminBackendApiService) => backendApi.deprecatePipelineTemplate({
        templateId: template.templateId,
        version: template.version
      }),
      'Pipeline template deprecation completed.'
    );
  }

  protected disablePipelineTemplate(template: PipelineTemplateSummary): void {
    this.runPipelineTemplateStateMutation(
      template,
      (backendApi: AdminBackendApiService) => backendApi.disablePipelineTemplate({
        templateId: template.templateId,
        version: template.version
      }),
      'Pipeline template disable completed.'
    );
  }

  protected reviewPipelineTemplateBinding(): void {
    const indexId = boundedInput(this.pipelineBindIndexId, 96);
    const templateId = boundedInput(this.pipelineBindTemplateId, 64);
    const descriptorFingerprint = boundedInput(this.pipelineBindFingerprint, 80);
    if (!indexId
        || !templateId
        || !descriptorFingerprint
        || !descriptorFingerprint.startsWith('sha256:')
        || !validNonNegativeInteger(this.pipelineBindVersion)
        || this.pipelineBindVersion < 1
        || this.operationLoading === 'pipelineMutation') {
      this.operationNotice = formErrorNotice('pipeline binding');
      return;
    }
    this.pipelineBindingReview = {
      indexId,
      templateId,
      version: this.pipelineBindVersion,
      descriptorFingerprint
    };
    this.operationNotice = {
      kind: 'success',
      message: 'Review the pipeline template snapshot binding before confirming.'
    };
  }

  protected cancelPipelineTemplateBindingReview(): void {
    this.pipelineBindingReview = undefined;
    this.operationNotice = {
      kind: 'success',
      message: 'Pipeline template binding review was cancelled.'
    };
  }

  protected bindPipelineTemplate(): void {
    if (!this.pipelineBindingReview || !this.backendApi || this.operationLoading === 'pipelineMutation') {
      this.operationNotice = formErrorNotice('pipeline binding review');
      return;
    }
    const review = this.pipelineBindingReview;
    this.operationLoading = 'pipelineMutation';
    this.backendApi.bindPipelineTemplate(review.indexId, {
      templateId: review.templateId,
      version: review.version,
      descriptorFingerprint: review.descriptorFingerprint
    }).subscribe((result: ApiResult<PipelineTemplateBindResponse>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.pipelineBindingReview = undefined;
      this.pipelineState = pipelineStateWithBindResult(this.pipelineState, result.body);
      this.operationNotice = {
        kind: 'success',
        message: `Pipeline template snapshot was bound to index ${this.safePipelineDisplay(result.body.indexId)}.`
      };
    }).add(() => this.requestViewRender());
  }

  protected simulatePipelineTemplate(): void {
    const templateId = boundedInput(this.pipelineSimulationTemplateId, 64);
    const input = boundedInput(this.pipelineSimulationInput, 4096);
    if (!templateId || !input || !this.backendApi || this.operationLoading === 'pipelineMutation') {
      this.operationNotice = formErrorNotice('pipeline simulation');
      return;
    }
    // Keep an earlier successful preview out of the result for this submission.
    this.pipelineState = pipelineStateWithSimulation(this.pipelineState, undefined);
    this.operationNotice = undefined;
    this.operationLoading = 'pipelineMutation';
    boundedAdminCall(this.backendApi.simulatePipelineTemplate(templateId, {
      input
    })).subscribe((result: ApiResult<PipelineSimulationResponse>) => {
      this.operationLoading = undefined;
      this.pipelineSimulationInput = '';
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.pipelineState = pipelineStateWithSimulation(this.pipelineState, result.body);
      this.operationNotice = {
        kind: 'success',
        message: 'Pipeline simulation completed. Raw input was cleared from memory.'
      };
    }).add(() => this.requestViewRender());
  }

  protected updatePipelineComponentSimulationPolicy(): void {
    const componentId = boundedInput(this.pipelinePolicyComponentId, 64);
    if (!componentId
        || this.pipelinePolicyConfirmation !== componentId
        || !this.backendApi
        || this.operationLoading === 'pipelineMutation') {
      this.operationNotice = formErrorNotice('pipeline component policy');
      return;
    }
    this.operationLoading = 'pipelineMutation';
    this.backendApi.updatePipelineComponentSimulationPolicy({
      componentId,
      simulationPolicy: this.pipelinePolicyValue
    }).subscribe((result: ApiResult<PipelineComponentPolicyResponse>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.pipelinePolicyConfirmation = '';
      this.pipelineState = pipelineStateWithComponent(this.pipelineState, result.body.component);
      this.operationNotice = {
        kind: 'success',
        message: `Simulation policy updated for component ${this.safePipelineDisplay(result.body.component.componentId)}.`
      };
    }).add(() => this.requestViewRender());
  }

  protected pipelinePolicyConfirmed(): boolean {
    return this.pipelinePolicyComponentId.length > 0 && this.pipelinePolicyConfirmation === this.pipelinePolicyComponentId;
  }

  protected setPipelinePolicyConfirmed(confirmed: boolean): void {
    this.pipelinePolicyConfirmation = confirmed ? this.pipelinePolicyComponentId : '';
  }

  protected createSubject(): void {
    const subjectId = boundedInput(this.createSubjectId, 64);
    const compartments = parseListInput(this.createSubjectCompartments, 128);
    if (!subjectId) {
      this.operationNotice = formErrorNotice('subject id');
      return;
    }
    if (compartments === undefined) {
      this.operationNotice = formErrorNotice('subject compartments');
      return;
    }
    const request = {
      subjectId,
      displayName: optionalBoundedInput(this.createSubjectDisplayName, 256),
      securityDomainId: optionalBoundedInput(this.createSubjectSecurityDomainId, 64),
      maxClearanceLabel: optionalBoundedInput(this.createSubjectMaxClearanceLabel, 128),
      maxClearanceRank: this.createSubjectMaxClearanceRank,
      compartments,
      integrityLabel: optionalBoundedInput(this.createSubjectIntegrityLabel, 128),
      integrityRank: this.createSubjectIntegrityRank
    };
    if (!validNonNegativeInteger(request.maxClearanceRank) || !validNonNegativeInteger(request.integrityRank)) {
      this.operationNotice = formErrorNotice('subject security ranks');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.createSecuritySubject(request),
      'Subject create request completed.',
      () => {
        this.createSubjectId = '';
        this.createSubjectDisplayName = '';
        this.refreshSubjects(false);
      }
    );
  }

  protected subjectDisableConfirmation(subjectId: string): string {
    return this.disableSubjectConfirmationById[subjectId] ?? '';
  }

  protected setSubjectDisableConfirmation(subjectId: string, value: string): void {
    this.disableSubjectConfirmationById = {
      ...this.disableSubjectConfirmationById,
      [subjectId]: value
    };
  }

  protected subjectDisableConfirmed(subjectId: string): boolean {
    return this.subjectDisableConfirmation(subjectId) === subjectId;
  }

  protected disableSubject(subjectId: string): void {
    if (!this.subjectDisableConfirmed(subjectId)) {
      this.operationNotice = {
        kind: 'error',
        message: 'Confirm the selected subject before disabling it.'
      };
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.disableSecuritySubject({
        subjectId
      }),
      'Subject disable request completed.',
      () => this.refreshSubjects(false)
    );
  }

  protected updateSubjectSecurity(): void {
    const subjectId = boundedInput(this.subjectSecuritySubjectId, 64);
    const maxClearanceLabel = boundedInput(this.subjectSecurityMaxClearanceLabel, 128);
    const integrityLabel = boundedInput(this.subjectSecurityIntegrityLabel, 128);
    const compartments = parseListInput(this.subjectSecurityCompartments, 128);
    if (!subjectId
        || !maxClearanceLabel
        || !integrityLabel
        || compartments === undefined
        || !validNonNegativeInteger(this.subjectSecurityMaxClearanceRank)
        || !validNonNegativeInteger(this.subjectSecurityIntegrityRank)) {
      this.operationNotice = formErrorNotice('subject security update');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.updateSubjectSecurity({
        subjectId,
        maxClearanceLabel,
        maxClearanceRank: this.subjectSecurityMaxClearanceRank,
        compartments,
        integrityLabel,
        integrityRank: this.subjectSecurityIntegrityRank
      }),
      'Subject security metadata update completed.',
      () => this.refreshSubjects(false)
    );
  }

  protected createGroup(): void {
    const groupId = boundedInput(this.createGroupId, 64);
    if (!groupId) {
      this.operationNotice = formErrorNotice('group id');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.createSecurityGroup({
        groupId,
        displayName: optionalBoundedInput(this.createGroupDisplayName, 256)
      }),
      'Group create request completed.',
      () => {
        this.createGroupId = '';
        this.createGroupDisplayName = '';
        this.refreshGroups(false);
      }
    );
  }

  protected groupDisableConfirmation(groupId: string): string {
    return this.disableGroupConfirmationById[groupId] ?? '';
  }

  protected setGroupDisableConfirmation(groupId: string, value: string): void {
    this.disableGroupConfirmationById = {
      ...this.disableGroupConfirmationById,
      [groupId]: value
    };
  }

  protected groupDisableConfirmed(groupId: string): boolean {
    return this.groupDisableConfirmation(groupId) === groupId;
  }

  protected disableGroup(groupId: string): void {
    if (!this.groupDisableConfirmed(groupId)) {
      this.operationNotice = {
        kind: 'error',
        message: 'Confirm the selected group before disabling it.'
      };
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.disableSecurityGroup({
        groupId
      }),
      'Group disable request completed.',
      () => this.refreshGroups(false)
    );
  }

  protected addSubjectToGroup(): void {
    this.mutateGroupMembership(true);
  }

  protected removeSubjectFromGroup(): void {
    this.mutateGroupMembership(false);
  }

  protected createRole(): void {
    const roleId = boundedInput(this.createRoleId, 64);
    const permissions = parseListInput(this.createRolePermissions, 128);
    if (!roleId || permissions === undefined || permissions.length === 0) {
      this.operationNotice = formErrorNotice('role id and permissions');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.createSecurityRole({
        roleId,
        permissions
      }),
      'Role create request completed.',
      () => {
        this.createRoleId = '';
        this.createRolePermissions = '';
        this.refreshRolesAndPermissions(false);
      }
    );
  }

  protected roleDisableConfirmation(roleId: string): string {
    return this.disableRoleConfirmationById[roleId] ?? '';
  }

  protected setRoleDisableConfirmation(roleId: string, value: string): void {
    this.disableRoleConfirmationById = {
      ...this.disableRoleConfirmationById,
      [roleId]: value
    };
  }

  protected roleDisableConfirmed(roleId: string): boolean {
    return this.roleDisableConfirmation(roleId) === roleId;
  }

  protected disableRole(roleId: string): void {
    if (!this.roleDisableConfirmed(roleId)) {
      this.operationNotice = {
        kind: 'error',
        message: 'Confirm the selected role before disabling it.'
      };
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.disableSecurityRole({
        roleId
      }),
      'Role disable request completed.',
      () => this.refreshRolesAndPermissions(false)
    );
  }

  protected updateRolePermissions(): void {
    const roleId = boundedInput(this.rolePermissionsRoleId, 64);
    const permissions = parseListInput(this.rolePermissionsValue, 128);
    if (!roleId || permissions === undefined || permissions.length === 0) {
      this.operationNotice = formErrorNotice('role permission replacement');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.updateRolePermissions({
        roleId,
        permissions
      }),
      'Role permission replacement completed.',
      () => this.refreshRolesAndPermissions(false)
    );
  }

  protected assignRole(): void {
    this.mutateRoleAssignment(true);
  }

  protected revokeRole(): void {
    this.mutateRoleAssignment(false);
  }

  protected updateSessionAssurance(): void {
    const policyId = boundedInput(this.sessionAssurancePolicyId, 64);
    const authenticationMethods = parseListInput(this.sessionAssuranceAuthenticationMethods, 128);
    const providerIds = parseListInput(this.sessionAssuranceProviderIds, 128);
    const maxClearanceLabel = boundedInput(this.sessionAssuranceMaxClearanceLabel, 128);
    const allowedCompartments = parseListInput(this.sessionAssuranceAllowedCompartments, 128);
    if (!policyId
        || authenticationMethods === undefined
        || authenticationMethods.length === 0
        || providerIds === undefined
        || !maxClearanceLabel
        || allowedCompartments === undefined
        || !validNonNegativeInteger(this.sessionAssuranceMaxClearanceRank)) {
      this.operationNotice = formErrorNotice('session assurance policy');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.updateSessionAssurancePolicy({
        policyId,
        enabled: this.sessionAssuranceEnabled,
        authenticationMethods,
        providerIds,
        maxClearanceLabel,
        maxClearanceRank: this.sessionAssuranceMaxClearanceRank,
        allowedCompartments
      }),
      'Session assurance policy update completed.'
    );
  }

  protected transferIndexOwner(): void {
    const indexId = boundedInput(this.indexOwnerTransferIndexId, 96);
    const ownerSubjectId = boundedInput(this.indexOwnerSubjectId, 64);
    if (!indexId || !ownerSubjectId) {
      this.operationNotice = formErrorNotice('index owner transfer');
      return;
    }
    if (this.indexOwnerTransferConfirmation !== indexId) {
      this.operationNotice = {
        kind: 'error',
        message: 'Confirm the selected index before transferring ownership.'
      };
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.transferIndexOwner({
        indexId,
        ownerSubjectId
      }),
      'Index owner transfer completed.',
      () => this.refreshIndexSecurity(false)
    );
  }

  protected indexOwnerTransferConfirmed(): boolean {
    return this.indexOwnerTransferIndexId.length > 0
      && this.indexOwnerTransferConfirmation === this.indexOwnerTransferIndexId;
  }

  protected setIndexOwnerTransferConfirmed(confirmed: boolean): void {
    this.indexOwnerTransferConfirmation = confirmed ? this.indexOwnerTransferIndexId : '';
  }

  protected grantIndexAcl(): void {
    this.mutateIndexAcl(true);
  }

  protected revokeIndexAcl(): void {
    this.mutateIndexAcl(false);
  }

  protected updateIndexConfidentiality(): void {
    const indexId = boundedInput(this.indexConfidentialityIndexId, 96);
    const classificationLevel = boundedInput(this.indexConfidentialityLevel, 128);
    const compartments = parseListInput(this.indexConfidentialityCompartments, 128);
    if (!indexId
        || !classificationLevel
        || compartments === undefined
        || !validNonNegativeInteger(this.indexConfidentialityRank)
        || !validConfidentialityReadRule(this.indexConfidentialityReadRule)
        || !validConfidentialityWriteRule(this.indexConfidentialityWriteRule)
        || !validConfidentialityCompartmentRule(this.indexConfidentialityCompartmentRule)) {
      this.operationNotice = formErrorNotice('index confidentiality policy');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.updateIndexConfidentiality({
        indexId,
        classificationLevel,
        classificationRank: this.indexConfidentialityRank,
        compartments,
        policy: {
          enabled: this.indexConfidentialityPolicyEnabled,
          readRule: this.indexConfidentialityReadRule,
          writeRule: this.indexConfidentialityWriteRule,
          compartmentRule: this.indexConfidentialityCompartmentRule,
          classificationLabel: classificationLevel,
          classificationRank: this.indexConfidentialityRank,
          compartments
        }
      }),
      'Index confidentiality update completed.',
      () => this.refreshIndexSecurity(false)
    );
  }

  protected updateIndexIntegrity(): void {
    const indexId = boundedInput(this.indexIntegrityIndexId, 96);
    const integrityLevel = boundedInput(this.indexIntegrityLevel, 128);
    const allowedIngestProfiles = parseListInput(this.indexIntegrityAllowedIngestProfiles, 128);
    if (!indexId
        || !integrityLevel
        || allowedIngestProfiles === undefined
        || !validNonNegativeInteger(this.indexIntegrityRank)
        || !validIntegrityReadRule(this.indexIntegrityReadRule)
        || !validIntegrityWriteRule(this.indexIntegrityWriteRule)) {
      this.operationNotice = formErrorNotice('index integrity policy');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.updateIndexIntegrity({
        indexId,
        integrityLevel,
        integrityRank: this.indexIntegrityRank,
        trustedIngestRequired: this.indexIntegrityTrustedIngestRequired,
        allowedIngestProfiles,
        policy: {
          enabled: this.indexIntegrityPolicyEnabled,
          readRule: this.indexIntegrityReadRule,
          writeRule: this.indexIntegrityWriteRule,
          integrityLabel: integrityLevel,
          integrityRank: this.indexIntegrityRank,
          trustedIngestRequired: this.indexIntegrityTrustedIngestRequired,
          allowedIngestProfiles
        }
      }),
      'Index integrity update completed.',
      () => this.refreshIndexSecurity(false)
    );
  }

  protected updateIndexLevelRegistries(): void {
    const indexId = boundedInput(this.indexLevelIndexId, 96);
    const confidentialityLevels = parseLevelRegistryInput(this.indexLevelConfidentialityLevels);
    const integrityLevels = parseLevelRegistryInput(this.indexLevelIntegrityLevels);
    if (!indexId || confidentialityLevels.length === 0 || integrityLevels.length === 0) {
      this.operationNotice = formErrorNotice('index level registries');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.updateIndexLevelRegistries({
        indexId,
        confidentialityLevels,
        integrityLevels
      }),
      'Index level registry replacement completed.',
      () => this.refreshIndexSecurity(false)
    );
  }

  protected updateIndexConflict(): void {
    const indexId = boundedInput(this.indexConflictIndexId, 96);
    const conflictClass = boundedInput(this.indexConflictClass, 128);
    const conflictGroup = boundedInput(this.indexConflictGroup, 128);
    if (!indexId || !conflictClass || !conflictGroup) {
      this.operationNotice = formErrorNotice('index conflict policy');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.updateIndexConflict({
        indexId,
        conflictClass,
        conflictGroup,
        policy: {
          enabled: this.indexConflictPolicyEnabled,
          conflictClass,
          conflictGroup
        }
      }),
      'Index conflict policy update completed.',
      () => this.refreshIndexSecurity(false)
    );
  }

  protected updateIndexAcceptedAuthentication(): void {
    const indexId = boundedInput(this.indexAcceptedAuthIndexId, 96);
    const allowedProviderIds = parseListInput(this.indexAcceptedAuthAllowedProviderIds, 128);
    const allowedProviderKindIds = parseListInput(this.indexAcceptedAuthAllowedProviderKindIds, 128);
    const allowedAuthenticationMethods = parseListInput(this.indexAcceptedAuthAllowedMethods, 128);
    const allowedEvidenceSchemaIds = parseListInput(this.indexAcceptedAuthAllowedEvidenceSchemaIds, 128);
    if (!indexId
        || allowedProviderIds === undefined
        || allowedProviderKindIds === undefined
        || allowedAuthenticationMethods === undefined
        || allowedEvidenceSchemaIds === undefined
        || !validNonNegativeInteger(this.indexAcceptedAuthMinimumAssuranceRank)) {
      this.operationNotice = formErrorNotice('index accepted-authentication policy');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => backendApi.updateIndexAcceptedAuthentication({
        indexId,
        allowedProviderIds,
        allowedProviderKindIds,
        allowedAuthenticationMethods,
        allowedEvidenceSchemaIds,
        minimumAssuranceRank: this.indexAcceptedAuthMinimumAssuranceRank,
        requireMfa: this.indexAcceptedAuthRequireMfa,
        allowDevelopmentProviders: this.indexAcceptedAuthAllowDevelopmentProviders,
        requireProductionEligibleProvider: this.indexAcceptedAuthRequireProductionEligibleProvider,
        rejectPublicProviders: this.indexAcceptedAuthRejectPublicProviders,
        serviceOnly: this.indexAcceptedAuthServiceOnly
      }),
      'Index accepted-authentication policy update completed.',
      () => this.refreshIndexSecurity(false)
    );
  }

  protected createIndex(): void {
    if (!this.backendApi) {
      this.markUnavailable();
      return;
    }

    const indexId = boundedInput(this.createIndexId, 96);
    const displayName = boundedInput(this.createDisplayName, 256);
    const ownerSubjectId = boundedInput(this.createOwnerSubjectId, 64);
    if (!indexId || !displayName || !ownerSubjectId) {
      this.operationNotice = {
        kind: 'error',
        message: 'Check the create-index fields. Values must be present and within the committed bounds.'
      };
      return;
    }

    this.operationLoading = 'create';
    this.backendApi.createIndex({
      indexId,
      displayName,
      ownerSubjectId,
      preset: this.createPreset
    }).subscribe((result: ApiResult<IndexLifecycleMutationResponse>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.createIndexId = '';
      this.createDisplayName = '';
      this.createOwnerSubjectId = '';
      this.operationResult = undefined;
      this.operationNotice = {
        kind: 'success',
        message: `Index ${result.body.indexId} was created. Current state: ${result.body.state}.`
      };
      this.refreshIndexes(false);
    }).add(() => this.requestViewRender());
  }

  protected openIndex(indexId: string): void {
    this.runLifecycleMutation('open', indexId, (backendApi: AdminBackendApiService) => backendApi.openIndex(indexId));
  }

  protected closeIndex(indexId: string): void {
    this.runLifecycleMutation('close', indexId, (backendApi: AdminBackendApiService) => backendApi.closeIndex(indexId));
  }

  protected autoStartValue(indexId: string): boolean {
    return this.autoStartByIndexId[indexId] ?? false;
  }

  protected setAutoStartValue(indexId: string, value: boolean): void {
    this.autoStartByIndexId = {
      ...this.autoStartByIndexId,
      [indexId]: value
    };
  }

  protected configureAutoStart(indexId: string): void {
    if (!this.backendApi) {
      this.markUnavailable();
      return;
    }
    const autoStart = this.autoStartValue(indexId);
    this.operationLoading = 'autoStart';
    this.backendApi.configureIndexAutoStart(indexId, {
      autoStart
    }).subscribe((result: ApiResult<IndexLifecycleMutationResponse>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.operationResult = undefined;
      this.operationNotice = {
        kind: 'success',
        message: `Auto-start was ${autoStart ? 'enabled' : 'disabled'} for ${result.body.indexId}.`
      };
      this.refreshIndexes(false);
    }).add(() => this.requestViewRender());
  }

  protected loadDiagnostics(indexId: string): void {
    if (!this.backendApi) {
      this.markUnavailable();
      return;
    }
    this.operationLoading = 'diagnostics';
    this.backendApi.indexDiagnostics(indexId).subscribe((result: ApiResult<OperationalResult>) => {
      this.handleOperationalResult(result, 'Diagnostics result is available.');
    }).add(() => this.requestViewRender());
  }

  protected runFsck(indexId: string): void {
    if (!this.backendApi) {
      this.markUnavailable();
      return;
    }
    // Fsck can change the serving state even when its HTTP response reports a failure.
    this.clearOperationState();
    this.operationLoading = 'fsck';
    this.backendApi.fsckIndex(indexId).subscribe((result: ApiResult<OperationalResult>) => {
      this.handleOperationalResult(result, 'Fsck result is available.');
      this.refreshIndexes(false);
    }).add(() => this.requestViewRender());
  }

  protected deleteConfirmation(indexId: string): string {
    return this.deleteConfirmationByIndexId[indexId] ?? '';
  }

  protected setDeleteConfirmation(indexId: string, value: string): void {
    this.deleteConfirmationByIndexId = {
      ...this.deleteConfirmationByIndexId,
      [indexId]: value
    };
  }

  protected deleteConfirmed(indexId: string): boolean {
    return this.deleteConfirmation(indexId) === indexId;
  }

  protected deleteIndex(indexId: string): void {
    if (!this.deleteConfirmed(indexId)) {
      this.operationNotice = {
        kind: 'error',
        message: 'Confirm the selected index before deleting it.'
      };
      return;
    }
    if (!this.backendApi) {
      this.markUnavailable();
      return;
    }
    this.operationLoading = 'delete';
    this.backendApi.deleteIndex(indexId).subscribe((result: ApiResult<OperationalResult>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.deleteConfirmationByIndexId = {
        ...this.deleteConfirmationByIndexId,
        [indexId]: ''
      };
      this.operationResult = result.body;
      this.operationNotice = {
        kind: 'success',
        message: 'The delete operation completed.'
      };
      this.refreshIndexes(false);
    }).add(() => this.requestViewRender());
  }

  private mutateGroupMembership(add: boolean): void {
    const groupId = boundedInput(this.groupMembershipGroupId, 64);
    const subjectId = boundedInput(this.groupMembershipSubjectId, 64);
    if (!groupId || !subjectId) {
      this.operationNotice = formErrorNotice('group membership');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => add
        ? backendApi.addSubjectToGroup({
          groupId,
          subjectId
        })
        : backendApi.removeSubjectFromGroup({
          groupId,
          subjectId
        }),
      add ? 'Subject was added to the group.' : 'Subject was removed from the group.',
      () => this.refreshGroups(false)
    );
  }

  private mutateRoleAssignment(assign: boolean): void {
    const roleId = boundedInput(this.roleAssignmentRoleId, 64);
    const subjectId = boundedInput(this.roleAssignmentSubjectId, 64);
    if (!roleId || !subjectId) {
      this.operationNotice = formErrorNotice('role assignment');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => assign
        ? backendApi.assignSecurityRole({
          roleId,
          subjectId
        })
        : backendApi.revokeSecurityRole({
          roleId,
          subjectId
        }),
      assign ? 'Role assignment completed.' : 'Role revocation completed.',
      () => {
        this.refreshSubjects(false);
        this.refreshRolesAndPermissions(false);
      }
    );
  }

  private mutateIndexAcl(grant: boolean): void {
    const indexId = boundedInput(this.indexAclIndexId, 96);
    const principalId = boundedInput(this.indexAclPrincipalId, 64);
    const permission = boundedInput(this.indexAclPermission, 128);
    if (!indexId || !principalId || !permission || !validPrincipalKind(this.indexAclPrincipalKind)) {
      this.operationNotice = formErrorNotice('index ACL mutation');
      return;
    }
    this.runSecurityMutation(
      (backendApi: AdminBackendApiService) => grant
        ? backendApi.grantIndexAcl({
          indexId,
          principalKind: this.indexAclPrincipalKind,
          principalId,
          permission
        })
        : backendApi.revokeIndexAcl({
          indexId,
          principalKind: this.indexAclPrincipalKind,
          principalId,
          permission
        }),
      grant ? 'Index ACL grant completed.' : 'Index ACL revoke completed.',
      () => this.refreshIndexSecurity(false)
    );
  }

  private refreshSubjects(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.subjectsState = unavailableState('Subject administration is unavailable in this frontend instance.');
      return;
    }
    this.operationLoading = 'securityRefresh';
    this.subjectsState = {
      kind: 'loading'
    };
    boundedAdminCall(this.backendApi.listSecuritySubjects()).subscribe((result: ApiResult<SubjectInventoryResponse>) => {
      this.operationLoading = undefined;
      this.subjectsState = inventoryStateFromResult(result, (body: SubjectInventoryResponse) => body.subjects);
    }).add(() => this.requestViewRender());
  }

  private refreshGroups(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.groupsState = unavailableState('Group administration is unavailable in this frontend instance.');
      return;
    }
    this.operationLoading = 'securityRefresh';
    this.groupsState = {
      kind: 'loading'
    };
    boundedAdminCall(this.backendApi.listSecurityGroups()).subscribe((result: ApiResult<GroupInventoryResponse>) => {
      this.operationLoading = undefined;
      this.groupsState = inventoryStateFromResult(result, (body: GroupInventoryResponse) => body.groups);
    }).add(() => this.requestViewRender());
  }

  private refreshRolesAndPermissions(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.rolesState = unavailableState('Role administration is unavailable in this frontend instance.');
      this.permissionsState = unavailableState('Permission catalog is unavailable in this frontend instance.');
      return;
    }
    this.operationLoading = 'securityRefresh';
    this.rolesState = {
      kind: 'loading'
    };
    this.permissionsState = {
      kind: 'loading'
    };
    forkJoin({
      roles: boundedAdminCall(this.backendApi.listSecurityRoles()),
      permissions: boundedAdminCall(this.backendApi.listSecurityPermissions())
    }).subscribe((result) => {
      this.operationLoading = undefined;
      this.rolesState = inventoryStateFromResult(result.roles, (body: RoleInventoryResponse) => body.roles);
      this.permissionsState = inventoryStateFromResult(
        result.permissions,
        (body: PermissionCatalogResponse) => body.permissions
      );
    }).add(() => this.requestViewRender());
  }

  private refreshIndexSecurity(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.indexSecurityState = unavailableState('Index security administration is unavailable in this frontend instance.');
      return;
    }
    this.operationLoading = 'securityRefresh';
    this.indexSecurityState = {
      kind: 'loading'
    };
    boundedAdminCall(this.backendApi.listIndexSecurity()).subscribe((result: ApiResult<IndexSecurityInventoryResponse>) => {
      this.operationLoading = undefined;
      this.indexSecurityState = inventoryStateFromResult(
        result,
        (body: IndexSecurityInventoryResponse) => body.indexes
      );
    }).add(() => this.requestViewRender());
  }

  private refreshKeys(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.keyState = {
        kind: 'unavailable',
        message: 'Key provider administration is unavailable in this frontend instance.'
      };
      return;
    }
    if (this.keyState.kind === 'loading') {
      return;
    }
    this.operationLoading = 'keyRefresh';
    this.selectedKeyProviderKind = '';
    this.selectedKeyReferenceId = '';
    this.keyState = {
      kind: 'loading'
    };
    forkJoin({
      providers: boundedAdminCall(this.backendApi.listKeyProviders()),
      adminKeys: boundedAdminCall(this.backendApi.listAdminKeys()),
      ownKeys: boundedAdminCall(this.backendApi.listOwnKeys())
    }).subscribe((result) => {
      this.operationLoading = undefined;
      if (!result.providers.ok) {
        this.markKeysUnavailable(result.providers.error);
        return;
      }
      if (!result.adminKeys.ok) {
        this.markKeysUnavailable(result.adminKeys.error);
        return;
      }
      if (!result.ownKeys.ok) {
        this.markKeysUnavailable(result.ownKeys.error);
        return;
      }
      this.keyState = {
        kind: 'ready',
        providers: result.providers.body.providers,
        adminKeys: result.adminKeys.body.keys,
        ownKeys: result.ownKeys.body.keys
      };
      const firstProvider = result.providers.body.providers[0];
      if (firstProvider) {
        this.keyGenerateProviderKind = firstProvider.providerKind;
        this.keyImportProviderKind = firstProvider.providerKind;
      }
    }).add(() => this.requestViewRender());
  }

  private refreshApiKeys(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    this.clearOneTimeApiKeySecret();
    if (!this.backendApi) {
      this.apiKeyState = {
        kind: 'unavailable',
        message: 'API-key lifecycle administration is unavailable in this frontend instance.'
      };
      return;
    }
    if (this.apiKeyState.kind === 'loading') {
      return;
    }
    this.operationLoading = 'apiKeyRefresh';
    this.selectedApiKeyCredentialId = '';
    this.apiKeyOperationReview = undefined;
    this.apiKeyState = {
      kind: 'loading'
    };
    boundedAdminCall(this.backendApi.listApiKeys()).subscribe((result: ApiResult<ApiKeyInventoryResponse>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        const notice = noticeFromError(result.error);
        this.apiKeyState = {
          kind: 'unavailable',
          message: notice.message,
          reference: notice.reference
        };
        return;
      }
      this.apiKeyState = {
        kind: 'ready',
        apiKeys: result.body.apiKeys
      };
    }).add(() => this.requestViewRender());
  }

  private clearOneTimeApiKeySecret(): void {
    if (this.apiKeyState.kind === 'ready' && this.apiKeyState.oneTimeSecret) {
      this.apiKeyState = {
        kind: 'ready',
        apiKeys: this.apiKeyState.apiKeys
      };
    }
  }

  private clearOneTimeRecoverySecret(): void {
    if (this.recoveryAdministrationState.kind === 'ready' && this.recoveryAdministrationState.oneTimeIssue) {
      this.recoveryAdministrationState = {
        kind: 'ready',
        result: this.recoveryAdministrationState.result
      };
    }
  }

  private refreshBrowserSessions(clearOperationState: boolean): void {
    if (this.sessionAdministrationBusy()) {
      return;
    }
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.sessionAdministrationState = {
        kind: 'unavailable',
        message: 'Browser-session administration is unavailable in this frontend instance.'
      };
      return;
    }
    if (!validWindowLimit(this.sessionInventoryLimit)) {
      this.operationNotice = formErrorNotice('browser-session inventory limit');
      return;
    }
    this.operationLoading = 'sessionRefresh';
    this.selectedBrowserSessionId = '';
    this.sessionOperationReview = undefined;
    this.sessionReviewTrigger = undefined;
    this.sessionAdministrationState = {
      kind: 'loading'
    };
    boundedAdminCall(this.backendApi.listBrowserSessions(this.sessionInventoryLimit)).subscribe((result) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        const notice = noticeFromError(result.error);
        this.sessionAdministrationState = {
          kind: 'unavailable',
          message: notice.message,
          reference: notice.reference
        };
        return;
      }
      this.sessionAdministrationState = {
        kind: 'ready',
        sessions: result.body.sessions
      };
    }).add(() => this.requestViewRender());
  }

  private recoveryOperationCall(
    review: RecoveryOperationReview
  ): Observable<ApiResult<RecoveryAdministrationResponse | RecoveryIssueResponse>> {
    if (!this.backendApi) {
      throw new Error('Backend API is unavailable.');
    }
    if (review.operation === 'updateContact') {
      return this.backendApi.updateSubjectRecoveryContact({
        subjectId: review.subjectId,
        contactValue: review.contactValue,
        clearContact: review.clearContact
      });
    }
    if (review.operation === 'issueRecovery') {
      return this.backendApi.issueSubjectRecovery({
        subjectId: review.subjectId,
        validityMinutes: review.validityMinutes,
        requireTotpRebind: review.requireTotpRebind
      });
    }
    return this.backendApi.invalidateSubjectRecovery({
      subjectId: review.subjectId
    });
  }

  private replaceApiKeyInState(apiKey: ApiKeySummary): readonly ApiKeySummary[] {
    if (this.apiKeyState.kind !== 'ready') {
      return [apiKey];
    }
    const retained = this.apiKeyState.apiKeys.filter(
      (current: ApiKeySummary) => current.credentialId !== apiKey.credentialId
    );
    return [...retained, apiKey].sort((left: ApiKeySummary, right: ApiKeySummary) =>
      left.credentialId.localeCompare(right.credentialId)
    );
  }

  private refreshExternalIdentity(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.externalIdentityState = {
        kind: 'unavailable',
        message: 'External identity administration is unavailable in this frontend instance.'
      };
      return;
    }
    if (this.externalIdentityState.kind === 'loading') {
      return;
    }
    if (!validWindowLimit(this.externalPolicyLimit) || !validWindowLimit(this.externalEnrollmentLimit)) {
      this.operationNotice = formErrorNotice('external identity window limits');
      return;
    }
    this.operationLoading = 'externalIdentityRefresh';
    this.externalIdentityOperationReview = undefined;
    this.selectedExternalBindingId = '';
    this.selectedExternalPolicyId = '';
    this.selectedExternalEnrollmentId = '';
    this.externalIdentityState = {
      kind: 'loading'
    };
    forkJoin({
      bindings: boundedAdminCall(this.backendApi.listExternalBindings()),
      policies: boundedAdminCall(this.backendApi.listExternalEnrollmentPolicies(this.externalPolicyLimit)),
      enrollments: boundedAdminCall(this.backendApi.listPendingExternalEnrollments(this.externalEnrollmentLimit))
    }).subscribe((result) => {
      this.operationLoading = undefined;
      if (!result.bindings.ok) {
        this.markExternalIdentityUnavailable(result.bindings.error);
        return;
      }
      if (!result.policies.ok) {
        this.markExternalIdentityUnavailable(result.policies.error);
        return;
      }
      if (!result.enrollments.ok) {
        this.markExternalIdentityUnavailable(result.enrollments.error);
        return;
      }
      this.externalIdentityState = {
        kind: 'ready',
        bindings: result.bindings.body.bindings,
        policies: result.policies.body.policies,
        enrollments: result.enrollments.body.enrollments
      };
    }).add(() => this.requestViewRender());
  }

  private externalIdentityOperationCall(
    review: ExternalIdentityOperationReview
  ): Observable<ApiResult<ExternalBindingMutationResponse | ExternalEnrollmentAdministrationResponse>> {
    if (!this.backendApi) {
      throw new Error('Backend API is unavailable.');
    }
    if (review.operation === 'createBinding') {
      return this.backendApi.createExternalBinding(this.externalBindingRequest(review));
    }
    if (review.operation === 'updateBinding') {
      return this.backendApi.updateExternalBinding({
        ...this.externalBindingRequest(review),
        mappingId: review.mappingId ?? ''
      });
    }
    if (review.operation === 'disableBinding') {
      return this.backendApi.disableExternalBinding({
        mappingId: review.mappingId ?? ''
      });
    }
    if (review.operation === 'createPolicy') {
      return this.backendApi.createExternalEnrollmentPolicy(this.externalPolicyRequest(review));
    }
    if (review.operation === 'updatePolicy') {
      return this.backendApi.updateExternalEnrollmentPolicy(this.externalPolicyRequest(review));
    }
    if (review.operation === 'disablePolicy') {
      return this.backendApi.disableExternalEnrollmentPolicy({
        policyId: review.policyId ?? ''
      });
    }
    if (review.operation === 'approveEnrollment') {
      return this.backendApi.approveExternalEnrollment({
        enrollmentId: review.enrollmentId ?? '',
        subjectId: review.subjectId
      });
    }
    if (review.operation === 'rejectEnrollment') {
      return this.backendApi.rejectExternalEnrollment({
        enrollmentId: review.enrollmentId ?? ''
      });
    }
    if (review.operation === 'expireEnrollment') {
      return this.backendApi.expireExternalEnrollment({
        enrollmentId: review.enrollmentId ?? ''
      });
    }
    return this.backendApi.simulateExternalEnrollment({
      providerId: review.providerId ?? '',
      certificateFingerprintSha256: review.certificateFingerprintSha256,
      evidenceKindId: review.evidenceKindId,
      evidenceSchemaId: review.evidenceSchemaId
    });
  }

  private externalBindingRequest(review: ExternalIdentityOperationReview) {
    return {
      subjectId: review.subjectId ?? '',
      providerId: review.providerId ?? '',
      certificateFingerprintSha256: review.certificateFingerprintSha256,
      evidenceKindId: review.evidenceKindId,
      evidenceSchemaId: review.evidenceSchemaId
    };
  }

  private externalPolicyRequest(review: ExternalIdentityOperationReview) {
    return {
      policyId: review.policyId ?? '',
      enabled: review.mode !== 'DISABLED',
      mode: review.mode ?? 'PENDING_APPROVAL',
      providerId: review.providerId ?? '',
      providerKindId: this.externalPolicyProviderKindId,
      evidenceKindId: review.evidenceKindId ?? '',
      evidenceSchemaId: review.evidenceSchemaId ?? '',
      matchMode: 'ANY' as const,
      defaultClearanceLabel: 'PUBLIC',
      defaultClearanceRank: 0,
      defaultIntegrityLabel: 'ORDINARY',
      defaultIntegrityRank: 0,
      defaultCompartments: [],
      defaultGroupIds: [],
      defaultRoleIds: [],
      fallbackToPending: true,
      pendingTtlMinutes: 1440
    };
  }

  private applyExternalIdentityOperationResult(
    body: ExternalBindingMutationResponse | ExternalEnrollmentAdministrationResponse
  ): void {
    if (!('policies' in body)) {
      this.refreshExternalIdentity(false);
      return;
    }
    this.externalIdentityState = {
      kind: 'ready',
      bindings: this.externalIdentityState.kind === 'ready' ? this.externalIdentityState.bindings : [],
      policies: body.policies,
      enrollments: body.enrollments,
      simulation: body.simulation
    };
  }

  private clearExternalIdentityForms(): void {
    this.externalBindingMappingId = '';
    this.externalBindingSubjectId = '';
    this.externalBindingCertificateFingerprint = '';
    this.externalPolicyId = '';
    this.externalEnrollmentDecisionId = '';
    this.externalEnrollmentDecisionSubjectId = '';
    this.externalSimulationCertificateFingerprint = '';
  }

  private markExternalIdentityUnavailable(error: RedactedError): void {
    const notice = noticeFromError(error);
    this.externalIdentityState = {
      kind: 'unavailable',
      message: notice.message,
      reference: notice.reference
    };
  }

  private markKeysUnavailable(error: RedactedError): void {
    const notice = noticeFromError(error);
    this.keyState = {
      kind: 'unavailable',
      message: notice.message,
      reference: notice.reference
    };
  }

  private runSecurityMutation(
    call: (backendApi: AdminBackendApiService) => Observable<ApiResult<SecurityMutationResponse>>,
    successMessage: string,
    afterSuccess?: () => void
  ): void {
    if (!this.backendApi) {
      this.operationNotice = {
        kind: 'error',
        message: 'Security administration is unavailable in this frontend instance.'
      };
      return;
    }
    this.operationLoading = 'securityMutation';
    call(this.backendApi).subscribe((result: ApiResult<SecurityMutationResponse>) => {
      this.operationLoading = undefined;
      this.operationResult = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.operationNotice = {
        kind: 'success',
        message: `${successMessage} Affected records: ${result.body.affectedCount}.`
      };
      afterSuccess?.();
    }).add(() => this.requestViewRender());
  }

  private keyOperationCall(review: KeyOperationReview): Observable<ApiResult<SecurityMutationResponse>> {
    if (!this.backendApi) {
      throw new Error('Backend API is unavailable.');
    }
    if (review.operation === 'generate') {
      return this.backendApi.generateKey({
        ownerSubjectId: review.ownerSubjectId ?? '',
        keyReferenceId: review.keyReferenceId,
        providerKind: review.providerKind ?? '',
        algorithmId: review.algorithmId ?? ''
      });
    }
    if (review.operation === 'import') {
      return this.backendApi.importMonitoredKey({
        filename: review.filename ?? '',
        ownerSubjectId: review.ownerSubjectId ?? '',
        keyReferenceId: review.keyReferenceId,
        providerKind: review.providerKind ?? '',
        algorithmId: review.algorithmId ?? ''
      });
    }
    if (review.operation === 'assign') {
      return this.backendApi.assignKey({
        keyReferenceId: review.keyReferenceId,
        ownerSubjectId: review.ownerSubjectId ?? ''
      });
    }
    if (review.operation === 'disableOwn') {
      return this.backendApi.disableOwnKey({
        keyReferenceId: review.keyReferenceId
      });
    }
    return this.backendApi.deleteOwnKey({
      keyReferenceId: review.keyReferenceId
    });
  }

  private clearKeySensitiveForms(): void {
    this.keyGenerateOwnerSubjectId = '';
    this.keyGenerateReferenceId = '';
    this.keyGenerateAlgorithmId = 'AES-256';
    this.keyImportFilename = '';
    this.keyImportOwnerSubjectId = '';
    this.keyImportReferenceId = '';
    this.keyImportAlgorithmId = 'AES-256';
    this.keyAssignReferenceId = '';
    this.keyAssignOwnerSubjectId = '';
    this.keyOwnReferenceId = '';
  }

  private clearOperationState(): void {
    this.operationNotice = undefined;
    this.operationResult = undefined;
  }

  private currentLanguage(): UiLanguage {
    return this.i18nService?.currentLanguage() ?? initialLanguage;
  }

  private refreshOperations(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.operationLoading = undefined;
      this.operationsState = {
        kind: 'unavailable',
        message: translate('admin.operationsUnavailableFrontendInstance', this.currentLanguage())
      };
      return;
    }
    if (this.operationsState.kind === 'loading') {
      return;
    }
    this.operationLoading = 'operationsRefresh';
    this.selectedOperationsRequestId = '';
    this.operationsState = {
      kind: 'loading'
    };
    forkJoin({
      activeRequests: boundedAdminCall(this.backendApi.activeRequests()),
      diagnostics: boundedAdminCall(this.backendApi.serverDiagnostics()),
      readiness: boundedAdminCall(this.backendApi.readyWithDetails()),
      liveness: boundedAdminCall(this.backendApi.live())
    }).subscribe((result) => {
      this.operationLoading = undefined;
      if (!result.activeRequests.ok) {
        this.markOperationsUnavailable(result.activeRequests.error);
        return;
      }
      if (!result.diagnostics.ok) {
        this.markOperationsUnavailable(result.diagnostics.error);
        return;
      }
      if (!result.readiness.ok) {
        this.markOperationsUnavailable(result.readiness.error);
        return;
      }
      if (!result.liveness.ok) {
        this.markOperationsUnavailable(result.liveness.error);
        return;
      }
      this.operationsState = {
        kind: 'ready',
        activeRequests: result.activeRequests.body.activeRequests,
        diagnostics: result.diagnostics.body,
        readiness: result.readiness.body,
        liveness: result.liveness.body,
        reference: operationReference(result.activeRequests.body)
      };
    }).add(() => this.requestViewRender());
  }

  private markOperationsUnavailable(error: RedactedError): void {
    const notice = noticeFromError(error);
    this.operationsState = {
      kind: 'unavailable',
      message: notice.message,
      reference: notice.reference
    };
  }

  private refreshPipeline(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.pipelineState = {
        kind: 'unavailable',
        message: 'Pipeline administration is unavailable in this frontend instance.'
      };
      return;
    }
    if (this.pipelineState.kind === 'loading') {
      return;
    }
    this.operationLoading = 'pipelineRefresh';
    this.pipelineState = {
      kind: 'loading'
    };
    forkJoin({
      components: boundedAdminCall(this.backendApi.listPipelineComponents()),
      templates: boundedAdminCall(this.backendApi.listPipelineTemplates())
    }).subscribe((result) => {
      this.operationLoading = undefined;
      if (!result.components.ok) {
        this.markPipelineUnavailable(result.components.error);
        return;
      }
      if (!result.templates.ok) {
        this.markPipelineUnavailable(result.templates.error);
        return;
      }
      this.pipelineState = {
        kind: 'ready',
        components: result.components.body.components,
        templates: result.templates.body.templates
      };
      const firstTemplate = result.templates.body.templates[0];
      if (firstTemplate) {
        this.pipelineBindTemplateId = firstTemplate.templateId;
        this.pipelineBindVersion = firstTemplate.version;
        this.pipelineBindFingerprint = firstTemplate.descriptorFingerprint;
        this.pipelineSimulationTemplateId = firstTemplate.templateId;
      }
      const firstComponent = result.components.body.components[0];
      if (firstComponent) {
        this.pipelinePolicyComponentId = firstComponent.componentId;
        this.pipelinePolicyValue = firstComponent.simulationPolicy;
      }
    }).add(() => this.requestViewRender());
  }

  private markPipelineUnavailable(error: RedactedError): void {
    const notice = noticeFromError(error);
    this.pipelineState = {
      kind: 'unavailable',
      message: notice.message,
      reference: notice.reference
    };
  }

  private documentServerPermissionPolicyRequest(): DocumentServerPermissionPolicyRequest | undefined {
    const domainId = boundedInput(this.documentServerPolicyDomainId, 64);
    if (!domainId || this.documentServerPolicyGrants.length === 0 || this.documentServerPolicyGrants.length > 256) {
      return undefined;
    }
    return {
      domainId,
      enabled: this.documentServerPolicyEnabled,
      grants: this.documentServerPolicyGrants.map((grant) => ({
        principalType: grant.principalType,
        principalId: grant.principalId,
        enabled: grant.enabled ?? true,
        permissions: documentServerPermissionNames.filter((permission) => grant.permissions.includes(permission))
      }))
    };
  }

  private applyDocumentServerPermissionPolicy(policy: DocumentServerPermissionPolicyResponse): void {
    this.documentServerPolicyDomainId = policy.domainId;
    this.documentServerPolicyEnabled = policy.enabled;
    this.documentServerPolicyGrants = policy.grants.map((grant) => ({
      principalType: grant.principalType,
      principalId: grant.principalId,
      enabled: grant.enabled ?? true,
      permissions: documentServerPermissionNames.filter((permission) => grant.permissions.includes(permission))
    }));
    this.documentServerPolicyState = {
      kind: 'ready',
      policy
    };
  }

  private refreshAudit(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.auditState = {
        kind: 'unavailable',
        message: 'Audit administration is unavailable in this frontend instance.'
      };
      return;
    }
    if (this.auditState.kind === 'loading') {
      return;
    }
    if (!validAuditLimit(this.auditLimit)) {
      this.operationNotice = formErrorNotice('audit summary limit');
      return;
    }
    this.operationLoading = 'auditRefresh';
    this.selectedAuditEventKey = '';
    this.auditState = {
      kind: 'loading'
    };
    boundedAdminCall(this.backendApi.auditEvents(this.auditLimit, this.auditOffset)).subscribe((result: ApiResult<AuditEventInventoryResponse>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.markAuditUnavailable(result.error);
        return;
      }
      this.auditOffset = result.body.offset;
      this.auditState = {
        kind: 'ready',
        chainValid: result.body.chainValid,
        chainDiagnostic: result.body.chainDiagnostic,
        eventCount: result.body.eventCount,
        totalEventCount: result.body.totalEventCount,
        limit: result.body.limit,
        offset: result.body.offset,
        hasNewer: result.body.hasNewer,
        hasOlder: result.body.hasOlder,
        events: result.body.events
      };
    }).add(() => this.requestViewRender());
  }

  private markAuditUnavailable(error: RedactedError): void {
    const notice = noticeFromError(error);
    this.auditState = {
      kind: 'unavailable',
      message: notice.message,
      reference: notice.reference
    };
  }

  private refreshIndexes(clearOperationState: boolean): void {
    if (clearOperationState) {
      this.clearOperationState();
    }
    if (!this.backendApi) {
      this.markUnavailable();
      return;
    }
    this.operationLoading = 'refresh';
    this.indexLifecycleState = {
      kind: 'loading'
    };
    boundedAdminCall(this.backendApi.listIndexes()).subscribe((result) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        const notice = noticeFromError(result.error);
        this.indexLifecycleState = {
          kind: 'unavailable',
          message: notice.message,
          reference: notice.reference
        };
        return;
      }
      this.indexLifecycleState = {
        kind: 'ready',
        indexes: result.body.indexes
      };
    }).add(() => this.requestViewRender());
  }

  private runLifecycleMutation(
    operationName: AdminOperationName,
    indexId: string,
    call: (backendApi: AdminBackendApiService) => Observable<ApiResult<IndexLifecycleMutationResponse>>
  ): void {
    if (!this.backendApi) {
      this.markUnavailable();
      return;
    }
    this.operationLoading = operationName;
    call(this.backendApi).subscribe((result: ApiResult<IndexLifecycleMutationResponse>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.operationResult = undefined;
      this.operationNotice = {
        kind: 'success',
        message: `Index ${result.body.indexId} is now ${result.body.state}.`
      };
      this.refreshIndexes(false);
    }).add(() => this.requestViewRender());
  }

  private runPipelineTemplateStateMutation(
    template: PipelineTemplateSummary,
    call: (backendApi: AdminBackendApiService) => Observable<ApiResult<PipelineTemplateMutationResponse>>,
    successMessage: string
  ): void {
    if (!this.pipelineTemplateConfirmed(template) || !this.backendApi) {
      this.operationNotice = formErrorNotice('pipeline template confirmation');
      return;
    }
    this.operationLoading = 'pipelineMutation';
    call(this.backendApi).subscribe((result: ApiResult<PipelineTemplateMutationResponse>) => {
      this.operationLoading = undefined;
      if (!result.ok) {
        this.operationNotice = noticeFromError(result.error);
        return;
      }
      this.pipelineTemplateConfirmationById = {
        ...this.pipelineTemplateConfirmationById,
        [template.templateId]: ''
      };
      this.pipelineState = pipelineStateWithTemplate(this.pipelineState, result.body.template);
      this.operationNotice = {
        kind: 'success',
        message: successMessage
      };
    }).add(() => this.requestViewRender());
  }

  private handleOperationalResult(result: ApiResult<OperationalResult>, successMessage: string): void {
    this.operationLoading = undefined;
    if (!result.ok) {
      this.operationNotice = noticeFromError(result.error);
      return;
    }
    this.operationResult = result.body;
    this.operationNotice = {
      kind: 'success',
      message: successMessage
    };
  }

  private markUnavailable(): void {
    this.operationLoading = undefined;
    this.indexLifecycleState = {
      kind: 'unavailable',
      message: 'Index lifecycle operations are unavailable in this frontend instance.'
    };
  }
}

function inventoryStateFromResult<T, R>(
  result: ApiResult<R>,
  readItems: (body: R) => readonly T[]
): AdminInventoryState<T> {
  if (!result.ok) {
    const notice = noticeFromError(result.error);
    return {
      kind: 'unavailable',
      message: notice.message,
      reference: notice.reference
    };
  }
  return {
    kind: 'ready',
    items: readItems(result.body)
  };
}

function unavailableState<T>(message: string): AdminInventoryState<T> {
  return {
    kind: 'unavailable',
    message
  };
}

function boundedAdminCall<T>(source: Observable<ApiResult<T>>): Observable<ApiResult<T>> {
  return source.pipe(
    take(1),
    timeout({
      first: adminRefreshTimeoutMs,
      with: () => of(errorResult(0, adminRefreshTimeoutError()))
    }),
    catchError(() => of(errorResult(0, adminRefreshTimeoutError())))
  );
}

function adminRefreshTimeoutError(): RedactedError {
  return {
    title: 'Backend unavailable',
    message: 'The backend endpoint did not complete the requested refresh.',
    category: 'backendUnavailable',
    statusCode: 0,
    retryable: true
  };
}

function operationReference(response: ActiveRequestListResponse): string {
  return `Request ${response.requestId}; correlation ${response.correlationId}`;
}

function pipelineStateWithDetail(
  state: AdminPipelineState,
  selectedTemplate: PipelineTemplateSummary
): AdminPipelineState {
  if (state.kind !== 'ready') {
    return state;
  }
  const updated = pipelineStateWithTemplate(state, selectedTemplate);
  if (updated.kind !== 'ready') {
    return state;
  }
  return {
    ...updated,
    selectedTemplate
  };
}

function pipelineStateWithTemplate(
  state: AdminPipelineState,
  template: PipelineTemplateSummary
): AdminPipelineState {
  if (state.kind !== 'ready') {
    return state;
  }
  const templates = state.templates.map((item: PipelineTemplateSummary) =>
    item.templateId === template.templateId ? template : item);
  return {
    ...state,
    templates,
    selectedTemplate: state.selectedTemplate?.templateId === template.templateId ? template : state.selectedTemplate
  };
}

function pipelineStateWithComponent(
  state: AdminPipelineState,
  component: PipelineComponentSummary
): AdminPipelineState {
  if (state.kind !== 'ready') {
    return state;
  }
  return {
    ...state,
    components: state.components.map((item: PipelineComponentSummary) =>
      item.componentId === component.componentId ? component : item)
  };
}

function pipelineStateWithBindResult(
  state: AdminPipelineState,
  bindResult: PipelineTemplateBindResponse
): AdminPipelineState {
  if (state.kind !== 'ready') {
    return state;
  }
  return {
    ...state,
    bindResult
  };
}

function pipelineStateWithSimulation(
  state: AdminPipelineState,
  simulation: PipelineSimulationResponse | undefined
): AdminPipelineState {
  if (state.kind !== 'ready') {
    return state;
  }
  return {
    ...state,
    simulation
  };
}

function auditEventKey(event: AuditEventSummary): string {
  return `${event.eventTime}|${event.requestId}|${event.correlationId}|${event.eventType}`;
}

function containsSensitivePipelineDisplayText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('rawquery')
      || lower.includes('stack trace')
      || lower.includes('providersecret')
      || lower.includes('begin certificate')
      || lower.includes('<script')
      || lower.includes('pluginurl')
      || lower.includes('serviceloader')
      || lower.includes('networkurl')
      || lower.includes('filepath')
      || lower.includes('classname')
      || lower.includes('implementationclass')
      || lower.includes('file://')
      || lower.includes('http://')
      || lower.includes('https://')
      || lower.includes('.jar')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || lower.includes('/private/')
      || /\borg\.[a-z0-9_.]+/i.test(value)
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function containsSensitiveAuditDisplayText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('apikey')
      || lower.includes('api key')
      || lower.includes('rawheader')
      || lower.includes('rawbody')
      || lower.includes('rawquery')
      || lower.includes('documentkey')
      || lower.includes('document text')
      || lower.includes('metadata=')
      || lower.includes('externalevidence')
      || lower.includes('rawclaim')
      || lower.includes('stack trace')
      || lower.includes('providersecret')
      || lower.includes('totp')
      || lower.includes('recoverysecret')
      || lower.includes('begin certificate')
      || lower.includes('canonical json')
      || lower.includes('jsonl')
      || lower.includes('hashchain')
      || lower.includes('chainstate')
      || lower.includes('hidden-index')
      || lower.includes('hidden-subject')
      || lower.includes('file://')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || lower.includes('/private/')
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function containsSensitiveKeyDisplayText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('apikey')
      || lower.includes('api key')
      || lower.includes('rawkey')
      || lower.includes('raw_key')
      || lower.includes('raw key')
      || lower.includes('keymaterial')
      || lower.includes('key_material')
      || lower.includes('key material')
      || lower.includes('privatekey')
      || lower.includes('private key')
      || lower.includes('fingerprint=')
      || lower.includes('rawfingerprint')
      || lower.includes('providersecret')
      || lower.includes('custody')
      || lower.includes('keyring')
      || lower.includes('kms-internal')
      || lower.includes('hsm-internal')
      || lower.includes('rawheader')
      || lower.includes('rawbody')
      || lower.includes('rawquery')
      || lower.includes('externalevidence')
      || lower.includes('rawclaim')
      || lower.includes('totp')
      || lower.includes('recoverysecret')
      || lower.includes('begin certificate')
      || lower.includes('stack trace')
      || lower.includes('implementationclass')
      || lower.includes('hidden-provider')
      || lower.includes('hidden-key')
      || lower.includes('hidden-index')
      || lower.includes('hidden-subject')
      || lower.includes('file://')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || lower.includes('/private/')
      || /\borg\.[a-z0-9_.]+/i.test(value)
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function containsSensitiveApiKeyDisplayText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('rawtoken')
      || lower.includes('raw token')
      || lower.includes('rawapikey')
      || lower.includes('raw api key')
      || lower.includes('api key')
      || lower.includes('apikey')
      || lower.includes('rawheader')
      || lower.includes('rawbody')
      || lower.includes('rawquery')
      || lower.includes('verifiervalue')
      || lower.includes('salt=')
      || lower.includes('hash=')
      || lower.includes('digest=')
      || lower.includes('verificationsecret')
      || lower.includes('providersecret')
      || lower.includes('fingerprint=')
      || lower.includes('custody')
      || lower.includes('keyring')
      || lower.includes('begin certificate')
      || lower.includes('stack trace')
      || lower.includes('hidden-provider')
      || lower.includes('hidden-key')
      || lower.includes('hidden-subject')
      || lower.includes('file://')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || /\borg\.[a-z0-9_.]+/i.test(value)
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function containsSensitiveExternalIdentityDisplayText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('rawtoken')
      || lower.includes('raw token')
      || lower.includes('access_token')
      || lower.includes('id_token')
      || lower.includes('refresh_token')
      || lower.includes('apikey')
      || lower.includes('api key')
      || lower.includes('rawheader')
      || lower.includes('rawbody')
      || lower.includes('rawquery')
      || lower.includes('rawevidence')
      || lower.includes('external evidence')
      || lower.includes('rawclaim')
      || lower.includes('claimvalue')
      || lower.includes('providersecret')
      || lower.includes('clientsecret')
      || lower.includes('begin certificate')
      || lower.includes('certificate material')
      || lower.includes('private key')
      || lower.includes('truststore')
      || lower.includes('fingerprint=')
      || lower.includes('stack trace')
      || lower.includes('hidden-provider')
      || lower.includes('hidden-subject')
      || lower.includes('hidden-binding')
      || lower.includes('hidden-policy')
      || lower.includes('hidden-enrollment')
      || lower.includes('file://')
      || lower.includes('/etc/')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || lower.includes('/private/')
      || /\borg\.[a-z0-9_.]+/i.test(value)
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function containsSensitiveDocumentServerPolicyDisplayText(value: string): boolean {
  const lower = value.toLowerCase();
  return lower.includes('authorization:')
      || lower.includes('bearer ')
      || lower.includes('rawtoken')
      || lower.includes('raw token')
      || lower.includes('accesstoken')
      || lower.includes('access_token')
      || lower.includes('jwt')
      || lower.includes('jws')
      || lower.includes('compact token')
      || lower.includes('payloadjson')
      || lower.includes('claimsjson')
      || lower.includes('cookie')
      || lower.includes('set-cookie')
      || lower.includes('privatekey')
      || lower.includes('private key')
      || lower.includes('secret')
      || lower.includes('credential')
      || lower.includes('password')
      || lower.includes('raw request body')
      || lower.includes('stack trace')
      || lower.includes('file://')
      || lower.includes('/etc/')
      || lower.includes('/var/')
      || lower.includes('\\users\\')
      || lower.includes('/private/')
      || lower.includes('<script')
      || /\borg\.[a-z0-9_.]+/i.test(value)
      || /\bjava\.[a-z0-9_.]+/i.test(value);
}

function formErrorNotice(scope: string): AdminOperationNotice {
  return {
    kind: 'error',
    message: `Check the ${scope} fields. Values must be present where required and within the committed bounds.`
  };
}

function boundedInput(value: string, maxLength: number): string | undefined {
  const trimmed = value.trim();
  if (trimmed.length === 0 || trimmed.length > maxLength) {
    return undefined;
  }
  return trimmed;
}

function isSafeMonitoredImportFilename(rawValue: string, filename: string): boolean {
  if (rawValue !== filename
      || filename === '.'
      || filename === '..'
      || filename.includes('..')
      || filename.includes('/')
      || filename.includes('\\')
      || /^[A-Za-z][A-Za-z0-9+.-]*:/.test(filename)
      || filename.includes('://')
      || filename.includes('?')
      || filename.includes('#')) {
    return false;
  }
  return /^[A-Za-z0-9._-]+$/.test(filename);
}

function optionalBoundedInput(value: string, maxLength: number): string | undefined {
  const trimmed = value.trim();
  if (trimmed.length === 0) {
    return undefined;
  }
  return trimmed.length <= maxLength ? trimmed : undefined;
}

function safeApiKeyLifecycleInput(value: string, maxLength: number): string | undefined {
  const trimmed = boundedInput(value, maxLength);
  if (!trimmed || containsSensitiveApiKeyDisplayText(trimmed) || !/^[A-Za-z0-9._:@-]+$/.test(trimmed)) {
    return undefined;
  }
  return trimmed;
}

function safeExternalIdentityInput(value: string, maxLength: number): string | undefined {
  const trimmed = boundedInput(value, maxLength);
  if (!trimmed || containsSensitiveExternalIdentityDisplayText(trimmed) || !/^[A-Za-z0-9._:@-]+$/.test(trimmed)) {
    return undefined;
  }
  return trimmed;
}

function optionalSafeExternalIdentityInput(value: string, maxLength: number): string | undefined {
  const trimmed = optionalBoundedInput(value, maxLength);
  if (!trimmed) {
    return undefined;
  }
  return containsSensitiveExternalIdentityDisplayText(trimmed) || !/^[A-Za-z0-9._:@-]+$/.test(trimmed)
    ? undefined
    : trimmed;
}

function safeExternalIdentityFingerprint(value: string): string | undefined {
  const trimmed = boundedInput(value, 80);
  if (!trimmed
      || containsSensitiveExternalIdentityDisplayText(trimmed)
      || !/^sha256:[A-Fa-f0-9]{64}$/.test(trimmed)) {
    return undefined;
  }
  return trimmed;
}

function parseListInput(value: string, maxLength: number): readonly string[] | undefined {
  const trimmed = value.trim();
  if (trimmed.length === 0) {
    return [];
  }
  const items: string[] = [];
  for (const item of trimmed.split(',')) {
    const parsed = boundedInput(item, maxLength);
    if (!parsed) {
      return undefined;
    }
    items.push(parsed);
  }
  return items;
}

function parseLevelRegistryInput(value: string): readonly AuthorizationLevelSummary[] {
  const trimmed = value.trim();
  if (trimmed.length === 0) {
    return [];
  }
  const levels: AuthorizationLevelSummary[] = [];
  for (const line of trimmed.split('\n')) {
    const parts = line.split(':');
    if (parts.length !== 3) {
      return [];
    }
    const levelId = boundedInput(parts[0], 128);
    const rank = Number(parts[1]);
    const enabledText = parts[2].trim().toLowerCase();
    if (!levelId || !validNonNegativeInteger(rank) || (enabledText !== 'true' && enabledText !== 'false')) {
      return [];
    }
    levels.push({
      levelId,
      rank,
      enabled: enabledText === 'true'
    });
  }
  return levels;
}

function validNonNegativeInteger(value: number): boolean {
  return Number.isInteger(value) && value >= 0 && value <= Number.MAX_SAFE_INTEGER;
}

function validPositiveInteger(value: number): boolean {
  return Number.isInteger(value) && value >= 1 && value <= Number.MAX_SAFE_INTEGER;
}

function validAuditLimit(value: number): boolean {
  return Number.isInteger(value) && value >= 1 && value <= 100;
}

function validWindowLimit(value: number): boolean {
  return Number.isInteger(value) && value >= 1 && value <= 100;
}

function validPrincipalKind(value: string): value is 'SUBJECT' | 'GROUP' | 'ROLE' {
  return value === 'SUBJECT' || value === 'GROUP' || value === 'ROLE';
}

function validConfidentialityReadRule(value: string): value is IndexConfidentialityReadRule {
  return value === 'NO_READ_UP' || value === 'SAME_LEVEL_READ' || value === 'READ_DISABLED';
}

function validConfidentialityWriteRule(value: string): value is IndexConfidentialityWriteRule {
  return value === 'NO_WRITE_DOWN'
      || value === 'SAME_LEVEL_WRITE'
      || value === 'TRUSTED_WRITE_ONLY'
      || value === 'WRITE_DISABLED';
}

function validConfidentialityCompartmentRule(value: string): value is IndexConfidentialityCompartmentRule {
  return value === 'REQUIRE_ALL' || value === 'IGNORE';
}

function validIntegrityReadRule(value: string): value is IndexIntegrityReadRule {
  return value === 'NO_READ_DOWN' || value === 'SAME_LEVEL_READ' || value === 'READ_UNRESTRICTED';
}

function validIntegrityWriteRule(value: string): value is IndexIntegrityWriteRule {
  return value === 'NO_WRITE_UP'
      || value === 'SAME_LEVEL_WRITE'
      || value === 'TRUSTED_WRITE_ONLY'
      || value === 'WRITE_DISABLED';
}

function noticeFromError(error: RedactedError): AdminOperationNotice {
  return {
    kind: 'error',
    message: adminOperationMessage(error),
    reference: operationalReference(error)
  };
}

function adminOperationMessage(error: RedactedError): string {
  if (error.statusCode === 401 || error.category === 'authenticationRequired') {
    return 'Sign in with an authorized administrator session before using this operation.';
  }
  if (error.statusCode === 403 || error.statusCode === 404 || error.category === 'authorizationDenied') {
    return 'The operation is not available for the current session or selected index.';
  }
  if (error.statusCode === 0 || error.category === 'backendUnavailable') {
    return 'The backend endpoint could not be reached through the current origin.';
  }
  return 'The operation could not be completed. No raw backend details are shown.';
}

function operationalReference(error: RedactedError): string | undefined {
  if (error.requestId && error.correlationId) {
    return `Request ${error.requestId}; correlation ${error.correlationId}`;
  }
  if (error.requestId) {
    return `Request ${error.requestId}`;
  }
  if (error.correlationId) {
    return `Correlation ${error.correlationId}`;
  }
  return undefined;
}

function navigationGroupTranslationKey(label: string): TranslationKey {
  switch (label) {
    case 'Overview and operations':
      return 'admin.group.operations';
    case 'Index management':
      return 'admin.group.index';
    case 'Security administration':
      return 'admin.group.security';
    case 'Access policy':
      return 'admin.group.access';
    case 'Identity and credentials':
      return 'admin.group.identity';
    case 'Audit':
      return 'admin.group.audit';
    case 'Pipelines and keys':
      return 'admin.group.pipelines';
    default:
      return 'admin.group.overview';
  }
}

function navigationItemTranslationKey(id: string): TranslationKey {
  switch (id) {
    case 'overview':
      return 'admin.nav.operationsOverview';
    case 'health-readiness':
      return 'admin.nav.healthReadiness';
    case 'active-requests':
      return 'admin.nav.activeRequests';
    case 'diagnostics-fsck':
      return 'admin.nav.diagnosticsFsck';
    case 'indexes':
      return 'admin.nav.indexes';
    case 'metaindexes':
      return 'admin.nav.metaindexes';
    case 'create-index':
      return 'admin.nav.createIndex';
    case 'auto-start':
      return 'admin.nav.autoStart';
    case 'subjects':
      return 'admin.nav.subjects';
    case 'groups':
      return 'admin.nav.groups';
    case 'roles-permissions':
      return 'admin.nav.rolesPermissions';
    case 'session-assurance':
      return 'admin.nav.sessionAssurance';
    case 'browser-sessions':
      return 'admin.nav.sessions';
    case 'recovery-administration':
      return 'admin.nav.recovery';
    case 'index-acls':
      return 'admin.nav.indexAcls';
    case 'labels-integrity':
      return 'admin.nav.labelsIntegrity';
    case 'conflict-policy':
      return 'admin.nav.conflictPolicy';
    case 'document-server-permission-policy':
      return 'admin.nav.documentServerPermissionPolicy';
    case 'api-keys':
      return 'admin.nav.apiKeys';
    case 'account-security':
      return 'admin.nav.accountSecurity';
    case 'external-bindings':
      return 'admin.nav.externalBindings';
    case 'enrollment-provisioning':
      return 'admin.nav.externalIdentity';
    case 'mtls-trusted-proxy':
      return 'admin.nav.authenticationStatus';
    case 'pipeline-templates':
      return 'admin.nav.pipelineTemplates';
    case 'index-template-bindings':
      return 'admin.nav.indexTemplateBindings';
    case 'key-providers-inventory':
      return 'admin.nav.keys';
    case 'audit-summaries':
      return 'admin.nav.audit';
    case 'evidence-diagnostics':
      return 'admin.nav.evidenceDiagnostics';
    default:
      return 'admin.nav.placeholder';
  }
}

function navigationItemById(id: string): AdminConsoleNavigationItem | undefined {
  for (const group of adminConsoleNavigationGroups) {
    const selected = group.items.find((item: AdminConsoleNavigationItem) => item.id === id);
    if (selected) {
      return selected;
    }
  }
  return undefined;
}

function navigationSummaryTranslationKey(id: string): TranslationKey {
  switch (id) {
    case 'overview':
      return 'admin.summary.operationsOverview';
    case 'health-readiness':
      return 'admin.summary.healthReadiness';
    case 'active-requests':
      return 'admin.summary.activeRequests';
    case 'diagnostics-fsck':
      return 'admin.summary.diagnosticsFsck';
    case 'evidence-diagnostics':
      return 'admin.summary.evidenceDiagnostics';
    case 'indexes':
      return 'admin.summary.indexes';
    case 'metaindexes':
      return 'admin.summary.metaindexes';
    case 'create-index':
      return 'admin.summary.createIndex';
    case 'auto-start':
      return 'admin.summary.autoStart';
    case 'subjects':
      return 'admin.summary.subjects';
    case 'groups':
      return 'admin.summary.groups';
    case 'roles-permissions':
      return 'admin.summary.rolesPermissions';
    case 'session-assurance':
      return 'admin.summary.sessionAssurance';
    case 'browser-sessions':
      return 'admin.summary.sessions';
    case 'recovery-administration':
      return 'admin.summary.recovery';
    case 'index-acls':
      return 'admin.summary.indexAcls';
    case 'labels-integrity':
      return 'admin.summary.labelsIntegrity';
    case 'conflict-policy':
      return 'admin.summary.conflictPolicy';
    case 'document-server-permission-policy':
      return 'admin.summary.documentServerPermissionPolicy';
    case 'api-keys':
      return 'admin.summary.apiKeys';
    case 'account-security':
      return 'admin.summary.accountSecurity';
    case 'external-bindings':
      return 'admin.summary.externalBindings';
    case 'enrollment-provisioning':
      return 'admin.summary.externalIdentity';
    case 'mtls-trusted-proxy':
      return 'admin.summary.authenticationStatus';
    case 'pipeline-templates':
      return 'admin.summary.pipelineTemplates';
    case 'index-template-bindings':
      return 'admin.summary.indexTemplateBindings';
    case 'key-providers-inventory':
      return 'admin.summary.keys';
    case 'audit-summaries':
      return 'admin.summary.audit';
    default:
      return 'admin.summary.placeholder';
  }
}
