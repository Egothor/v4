# Authenticate backup archives and source audit checkpoints

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Recovery procedure</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-clipboard-check-outline:</span> Assessors</span>
</div>

The Document Server appends JSON Lines to its source audit file. The Search Server's audit-chain verifier applies to a different store. When the deployment needs independently verifiable backup integrity, sign the archive inventory outside both services. The example uses an Ed25519 evidence key. Its public half must reach the recovery operator through a trust channel independent of the captured archive. The document-token verification key serves a different purpose.

## Establish the capture boundary

```mermaid
flowchart TB
    A["Quiescent capture: five volume archives"] --> B["Hash fixed archive inventory"]
    A --> C["Hash exact source-audit member and record its length"]
    C --> B
    B --> D["Evidence signer: detached Ed25519 signature"]
    D --> V["Verify before volume import"]
    K["Independently trusted public evidence key"] --> V
    V --> R["Restore, perform checks, stop writes"]
    R --> P["Verify captured prefix in restored audit"]
    C --> P
```

*Decision order.* The signature binds the five archive digests and the source-audit checkpoint. The checkpoint permits later append operations while preserving evidence for the captured prefix. The archive import and the live-service checks follow the verification gate.

The signed inventory covers the fixed archive filenames in capture order and a checkpoint with the source audit's byte length and SHA-256 digest. The capture operator identifies exactly one regular audit file in the stopped-writer tar. Select its exact member name and check its file type with `tar -tvf`. Record the member name with the capture record. With a nested configured audit path, use the corresponding relative member. The signing step reads that member to a private temporary file without unpacking the archive into a restore directory.

Hold the signing key with the evidence custodian, separately from the service keys, the backup bundle, and the recovery host. Record the approved capture and the fingerprint of its signed inventory in the protected recovery record. A valid signature confirms the selected bytes were signed with the trusted key. The operator must also select the approved capture. Signature verification by itself cannot distinguish the intended capture from an older valid one.

## Sign and verify

Save the following script as `backup-evidence.sh` under an operator-controlled directory. Run it with Bash, GNU coreutils, GNU tar, and OpenSSL 3 or later on private files from a [quiescent five-volume capture](backup-and-restore.md#stopped-writer-export-and-import-with-podman). After sealing, store the five archives, checkpoint, signed inventory and detached signature together. Keep the approved public key and selected capture record separately. Retain the deployed configuration and recovery key-custody references through the existing backup procedure.

??? example "Backup evidence script"

    ```bash title="backup-evidence.sh"
    #!/usr/bin/env bash
    set -euo pipefail
    export LC_ALL=C
    umask 077

    archives=(egothor-state.tar egothor-logs.tar egothor-document-server-store.tar
      egothor-document-server-audit.tar egothor-document-server-verification.tar)
    checkpoint=source-audit.checkpoint
    manifest=backup-evidence.sha256
    signature=backup-evidence.sig

    fail() {
      local code=$1
      shift
      printf '%s\n' "$*" >&2
      exit "$code"
    }

    require_regular_file() {
      [[ -f "$1" && ! -L "$1" ]] || fail 4 'Required evidence file is missing or is not a regular file.'
    }

    verify_bundle() {
      local bundle=$1
      local trusted_key=$2
      local approved_digest=$3
      local digest
      local expected_manifest_bytes=0
      local name

      [[ "$approved_digest" =~ ^[0-9a-f]{64}$ ]] || fail 2 'Expected the approved inventory SHA-256 digest.'
      for name in "${archives[@]}" "$checkpoint" "$manifest" "$signature"; do
        require_regular_file "$bundle/$name"
      done
      for name in "${archives[@]}" "$checkpoint"; do
        # GNU sha256sum writes 64 hex digits, two spaces, the name and a newline.
        ((expected_manifest_bytes += 67 + ${#name}))
      done
      [[ "$(stat -c %s -- "$bundle/$manifest")" == "$expected_manifest_bytes" \
         && "$(stat -c %s -- "$bundle/$signature")" == 64 ]] ||
        fail 4 'Unexpected inventory or signature length.'
      digest=$(sha256sum < "$bundle/$manifest") || fail 4 'Could not hash the signed inventory.'
      [[ "${digest%% *}" == "$approved_digest" ]] || fail 4 'Inventory is not the approved capture.'
      openssl pkeyutl -verify -pubin -inkey "$trusted_key" -rawin \
        -in "$bundle/$manifest" -sigfile "$bundle/$signature" >/dev/null ||
        fail 3 'Backup signature rejected.'
      (cd "$bundle" && sha256sum -- "${archives[@]}" "$checkpoint") |
        cmp -s - "$bundle/$manifest" ||
        fail 4 'Backup inventory or archive digest mismatch.'
      printf 'Backup signature and five archive digests verified.\n'
    }

    case "${1:-}" in
      seal)
        (( $# == 4 )) || fail 2 'Usage: seal BUNDLE AUDIT_TAR_MEMBER SIGNING_KEY'
        bundle=$2
        member=$3
        signing_key=$4
        for target in "$checkpoint" "$manifest" "$signature"; do
          [[ ! -e "$bundle/$target" && ! -L "$bundle/$target" ]] ||
            fail 2 'Evidence output already exists. Use a fresh capture.'
        done
        for name in "${archives[@]}"; do
          require_regular_file "$bundle/$name"
        done
        listing=$(tar -tvf "$bundle/egothor-document-server-audit.tar" -- "$member") ||
          fail 2 'Could not locate the selected audit member.'
        [[ "$listing" == -* && "$listing" != *$'\n'* ]] ||
          fail 2 'Select exactly one regular audit member.'

        scratch=$(mktemp -d "$bundle/.audit-evidence.XXXXXX")
        trap 'rm -rf -- "$scratch"' EXIT
        tar -xOf "$bundle/egothor-document-server-audit.tar" -- "$member" > "$scratch/source.jsonl"
        [[ -s "$scratch/source.jsonl" ]] || fail 2 'The selected audit log is empty.'
        digest=$(sha256sum < "$scratch/source.jsonl")
        bytes=$(wc -c < "$scratch/source.jsonl")

        set -o noclobber
        printf '%s %s\n' "$bytes" "${digest%% *}" > "$bundle/$checkpoint"
        (cd "$bundle" && sha256sum -- "${archives[@]}" "$checkpoint" > "$manifest")
        openssl pkeyutl -sign -inkey "$signing_key" -rawin \
          -in "$bundle/$manifest" > "$bundle/$signature"
        printf 'Signed five archive digests and the source audit checkpoint.\n'
        ;;
      verify)
        (( $# == 4 )) || fail 2 'Usage: verify BUNDLE TRUSTED_PUBLIC_KEY APPROVED_SHA256'
        verify_bundle "$2" "$3" "$4"
        ;;
      prefix)
        (( $# == 5 )) || fail 2 'Usage: prefix BUNDLE TRUSTED_PUBLIC_KEY APPROVED_SHA256 RESTORED_SOURCE_LOG'
        verify_bundle "$2" "$3" "$4"
        read -r bytes expected extra < "$2/$checkpoint" ||
          fail 4 'Missing checkpoint record.'
        [[ "$bytes" =~ ^[1-9][0-9]*$ && "$expected" =~ ^[0-9a-f]{64}$ && -z "$extra" ]] ||
          fail 4 'Invalid checkpoint record.'
        actual=$(head -c "$bytes" -- "$5" | sha256sum) ||
          fail 5 'Could not read the restored source audit prefix.'
        [[ "${actual%% *}" == "$expected" ]] ||
          fail 5 'Restored source audit prefix does not match the signed checkpoint.'
        printf 'Restored source audit prefix verified (%s bytes).\n' "$bytes"
        ;;
      *)
        fail 2 'Choose seal, verify or prefix.'
        ;;
    esac
    ```

At the capture station, set `bundle` to the directory containing the five exported archives, `audit_member` to the exact archive member, and `signing_key` to the protected evidence key path. Sign only after the writers have stopped and the capture is complete.

```bash
bash backup-evidence.sh seal "$bundle" "$audit_member" "$signing_key" &&
  sha256sum -- "$bundle/backup-evidence.sha256"
```

Record that last digest in the independently held capture record. If sealing fails, review the cause and use fresh evidence staging. Reuse the same five unchanged archives when their coherent capture and completeness are established.

At the recovery station, set `trusted_public_key` to the independently trusted evidence key file and `approved_sha256` to the 64 hexadecimal digits recorded for the approved capture. The command checks this digest, verifies the signature, and regenerates the inventory against the exact five expected names and the checkpoint.

```bash
bash backup-evidence.sh verify "$bundle" "$trusted_public_key" "$approved_sha256"
```

Require exit status zero **before importing any volume**. Use the same verified files for import and keep them under controlled custody between verification and use.

After restoring the service, run the [acceptance checks](recovery-acceptance.md), stop writers again, and obtain the restored source audit through a separately exported audit volume. Set `restored_log` to the extracted log. Verify the captured prefix:

```bash
bash backup-evidence.sh prefix "$bundle" "$trusted_public_key" "$approved_sha256" "$restored_log"
```

This command independently verifies the same bundle and hashes exactly the number of captured bytes from the restored log. Changes, missing bytes, or unreadable files fail the check. The prefix comparison preserves byte identity and permits appends. Check that the copied log ends at a complete JSONL record as part of the service acceptance procedure. Verify any expected appended operations and their event identities as part of service acceptance. The script authenticates the **captured prefix** and leaves event completeness, post-capture integrity, durable retention, and backend chain validation to their own controls.

| Exit status | Decision |
| ---: | --- |
| 0 | The requested verification completed. For `prefix`, both bundle and prefix matched. |
| 2 | Invocation or capture input was invalid. Correct the input before retrying. |
| 3 | Signature verification failed. Check the trusted public key, the selected inventory and the signature. |
| 4 | The approved capture, inventory, archive bytes or checkpoint failed validation. Obtain a coherent copy of the selected capture. |
| 5 | The restored prefix could not be read or differed from the signed checkpoint. Preserve the evidence and investigate the restore. |

A failed command during sealing can also return its own nonzero tool status. A failed signature or digest check ends this acceptance path before any restore command is run.

## Rehearse on synthetic files

The fixture creates five small tar files and two temporary evidence keys. The five tars contain only synthetic records and stand in for volume exports. The script tests verification before and after a valid audit append. It then checks a different public key, a different approved digest, an archive placed under the wrong expected filename, and a restored audit missing its captured prefix.

From the repository root, create `build/docs-audit-evidence/` and save the two listings there as `backup-evidence.sh` and `run-fixture.sh`. Run:

```bash
bash build/docs-audit-evidence/run-fixture.sh
```

??? example "Synthetic fixture and expected failures"

    ```bash title="run-fixture.sh"
    #!/usr/bin/env bash
    set -euo pipefail
    umask 077
    client="$PWD/build/docs-audit-evidence/backup-evidence.sh"
    work=$(mktemp -d build/audit-evidence.XXXXXX)
    mkdir "$work/bundle" "$work/private" "$work/owner"
    bundle="$work/bundle"
    policy="$work/owner/trusted.pem"

    openssl genpkey -algorithm ED25519 -out "$work/private/signer.pem"
    openssl pkey -in "$work/private/signer.pem" -pubout -out "$policy"
    printf '%s\n' '{"operation":"SOURCE_KEY_READ_CURRENT","outcome":"AUTHORIZED","requestId":"fixture-before"}' > "$work/owner/document-server-audit.jsonl"
    for volume in egothor-state egothor-logs egothor-document-server-store egothor-document-server-verification; do
      printf '%s\n' "$volume" > "$work/owner/$volume.txt"
      tar -cf "$bundle/$volume.tar" -C "$work/owner" "$volume.txt"
    done
    tar -cf "$bundle/egothor-document-server-audit.tar" -C "$work/owner" document-server-audit.jsonl
    bash "$client" seal "$bundle" document-server-audit.jsonl "$work/private/signer.pem"
    approved=$(sha256sum < "$bundle/backup-evidence.sha256")
    approved=${approved%% *}
    bash "$client" verify "$bundle" "$policy" "$approved"

    cp "$work/owner/document-server-audit.jsonl" "$work/owner/restored.jsonl"
    printf '%s\n' '{"operation":"SOURCE_KEY_READ_CURRENT","outcome":"SUCCEEDED","requestId":"fixture-after"}' >> "$work/owner/restored.jsonl"
    bash "$client" prefix "$bundle" "$policy" "$approved" "$work/owner/restored.jsonl"

    expect_exit() {
      local expected=$1
      shift
      local actual=0
      "$@" || actual=$?
      test "$actual" -eq "$expected"
      printf 'Exit status: %s\n' "$actual"
    }
    openssl genpkey -algorithm ED25519 -out "$work/private/unrelated.pem"
    openssl pkey -in "$work/private/unrelated.pem" -pubout -out "$work/owner/unrelated-public.pem"
    expect_exit 3 bash "$client" verify "$bundle" "$work/owner/unrelated-public.pem" "$approved"

    unapproved=$(sha256sum < /dev/null)
    expect_exit 4 bash "$client" verify "$bundle" "$policy" "${unapproved%% *}"

    mkdir "$work/mismatched"
    cp "$bundle/"* "$work/mismatched/"
    cp "$bundle/egothor-logs.tar" "$work/mismatched/egothor-state.tar"
    expect_exit 4 bash "$client" verify "$work/mismatched" "$policy" "$approved"

    : > "$work/owner/empty.jsonl"
    expect_exit 5 bash "$client" prefix "$bundle" "$policy" "$approved" "$work/owner/empty.jsonl"
    ```

The fixture exited `0` after checking the four expected failure cases. The provider diagnostic for the unrelated key is omitted below.

```console
Signed five archive digests and the source audit checkpoint.
Backup signature and five archive digests verified.
Backup signature and five archive digests verified.
Restored source audit prefix verified (92 bytes).
Backup signature rejected.
Exit status: 3
Inventory is not the approved capture.
Exit status: 4
Backup inventory or archive digest mismatch.
Exit status: 4
Backup signature and five archive digests verified.
Restored source audit prefix does not match the signed checkpoint.
Exit status: 5
```

This run covers the offline evidence gate. The [classified-source restore](recovery-acceptance.md#observed-results-for-the-classified-witness) separately proves selected live-service outcomes after importing five actual volumes. The signed capture procedure remains to be qualified with the deployment's evidence custodian and storage profile.

For total archive size \(A\) and captured audit length \(S\), bundle verification reads \(\Theta(A)\) archive bytes, with a small additional manifest and checkpoint. The prefix command repeats the bundle check and reads up to \(S\) source-audit bytes. Budget that read work for large captures and reserve temporary space for the extracted audit member during sealing. Keep the signed evidence under independent custody so that recovery can distinguish a verified copy from an unverified replacement.
