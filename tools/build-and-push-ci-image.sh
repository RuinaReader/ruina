#!/usr/bin/env bash

set -euo pipefail

usage() {
    cat <<'EOF'
Usage: tools/build-and-push-ci-image.sh [--engine podman|docker] [--registry IMAGE] [--tag TAG] [--push]

Build the local CI image and optionally push it to a registry.

Environment variables:
  CI_IMAGE_REGISTRY   Registry image name (default: registry.gitlab.com/<namespace>/<project>/android-ci)
  CI_IMAGE_TAG        Image tag (default: latest)
  CI_IMAGE_PUSH       Set to 1 to push after build
  CI_REGISTRY_USER     Registry username for login
  CI_REGISTRY_PASSWORD Registry password or token for login
EOF
}

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
containerfile="${script_dir}/local-ci/Containerfile"
build_context="${script_dir}/local-ci"
engine=""
registry_image="${CI_IMAGE_REGISTRY:-}"
tag="${CI_IMAGE_TAG:-latest}"
push_image="${CI_IMAGE_PUSH:-0}"

while [ "$#" -gt 0 ]; do
    case "$1" in
        --engine)
            engine="${2:-}"
            shift 2
            ;;
        --engine=*)
            engine="${1#*=}"
            shift
            ;;
        --registry)
            registry_image="${2:-}"
            shift 2
            ;;
        --registry=*)
            registry_image="${1#*=}"
            shift
            ;;
        --tag)
            tag="${2:-}"
            shift 2
            ;;
        --tag=*)
            tag="${1#*=}"
            shift
            ;;
        --push)
            push_image=1
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo "Unknown option: $1" >&2
            usage >&2
            exit 2
            ;;
    esac
done

if [ -z "${registry_image}" ]; then
    if [ -n "${CI_REGISTRY_IMAGE:-}" ]; then
        registry_image="${CI_REGISTRY_IMAGE}/android-ci"
    elif [ -n "${CI_PROJECT_PATH:-}" ]; then
        registry_image="registry.gitlab.com/${CI_PROJECT_PATH}/android-ci"
    else
        echo "Set CI_IMAGE_REGISTRY or run in GitLab CI to infer the registry image name." >&2
        exit 1
    fi
fi

if [ -z "${engine}" ]; then
    if command -v podman >/dev/null 2>&1; then
        engine="podman"
    elif command -v docker >/dev/null 2>&1; then
        engine="docker"
    else
        echo "Neither podman nor docker is installed" >&2
        exit 1
    fi
fi

if [ "${engine}" = "docker" ]; then
    build_cmd=(docker build -t "${registry_image}:${tag}" -f "${containerfile}" "${build_context}")
else
    build_cmd=(podman build -t "${registry_image}:${tag}" -f "${containerfile}" "${build_context}")
fi

"${build_cmd[@]}"

if [ "${push_image}" = "1" ]; then
    if [ -n "${CI_REGISTRY_USER:-}" ] && [ -n "${CI_REGISTRY_PASSWORD:-}" ]; then
        registry_host="${registry_image%%/*}"
        printf '%s' "${CI_REGISTRY_PASSWORD}" | "${engine}" login "${registry_host}" -u "${CI_REGISTRY_USER}" --password-stdin
    fi
    "${engine}" push "${registry_image}:${tag}"
fi
