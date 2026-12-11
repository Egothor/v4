# EGOTHOR v4 Frontend Static Container

This directory packages the Angular frontend as immutable static assets served by NGINX OSS. The
image name used by I24 scenarios is `egothor-v4-frontend`.

Build from the repository root:

```bash
podman build -f packaging/frontend/Containerfile -t egothor-v4-frontend:dev .
```

The runtime image contains only NGINX configuration, built static assets, and a no-secret runtime
configuration file at `/usr/share/nginx/html/assets/config/egothor-runtime-config.json`. It does not
contain the source tree, `node_modules`, npm cache, Gradle cache, `.git`, certificates, credentials,
provider secrets, API keys, or audit/evidence artifacts.

The container listens on port `8080` as the non-root `nginx` user. Operators should run it with a
read-only root filesystem and tmpfs mounts for `/tmp` and `/var/cache/nginx` where supported.

The static frontend container does not proxy `/v1`, `/oauth2`, or `/saml` routes. Production
deployments should place it behind the consolidated or split trusted reverse-proxy scenarios in
`packaging/reverse-proxy/nginx/`.
