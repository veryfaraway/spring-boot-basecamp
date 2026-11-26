#!/usr/bin/env sh
set -eu

usage() {
    cat <<'EOF'
Usage:
  ./scripts/init-project.sh \
    --group <gradle-group> \
    --package <base-java-package> \
    --name <project-name> \
    --app-class <ApplicationClassName>

Example:
  ./scripts/init-project.sh \
    --group com.acme \
    --package com.acme.commerce \
    --name commerce-api \
    --app-class CommerceApplication
EOF
}

NEW_GROUP=""
NEW_PACKAGE=""
NEW_NAME=""
NEW_APP_CLASS=""

while [ "$#" -gt 0 ]; do
    case "$1" in
        --group)
            [ "$#" -ge 2 ] || { echo "Error: --group requires a value." >&2; exit 1; }
            NEW_GROUP="$2"
            shift 2
            ;;
        --package)
            [ "$#" -ge 2 ] || { echo "Error: --package requires a value." >&2; exit 1; }
            NEW_PACKAGE="$2"
            shift 2
            ;;
        --name)
            [ "$#" -ge 2 ] || { echo "Error: --name requires a value." >&2; exit 1; }
            NEW_NAME="$2"
            shift 2
            ;;
        --app-class)
            [ "$#" -ge 2 ] || { echo "Error: --app-class requires a value." >&2; exit 1; }
            NEW_APP_CLASS="$2"
            shift 2
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo "Error: Unknown option '$1'" >&2
            usage >&2
            exit 1
            ;;
    esac
done

if [ -z "$NEW_GROUP" ] || [ -z "$NEW_PACKAGE" ] || [ -z "$NEW_NAME" ] || [ -z "$NEW_APP_CLASS" ]; then
    echo "Error: All four options (--group, --package, --name, --app-class) are required." >&2
    usage >&2
    exit 1
fi

is_java_keyword() {
    case "$1" in
        abstract|assert|boolean|break|byte|case|catch|char|class|const|continue|\
        default|do|double|else|enum|exports|extends|final|finally|float|for|goto|\
        if|implements|import|instanceof|int|interface|long|module|native|new|null|\
        package|private|protected|public|record|return|short|static|strictfp|super|\
        switch|synchronized|this|throw|throws|transient|true|try|var|void|volatile|\
        while|yield|_)
            return 0
            ;;
        *)
            return 1
            ;;
    esac
}

validate_dot_identifier() {
    label="$1"
    val="$2"
    if ! printf '%s' "$val" | grep -Eq '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)*$'; then
        echo "Error: Invalid $label '$val'. Must be lowercase dot-separated Java identifiers (no hyphens)." >&2
        exit 1
    fi
    OLD_IFS="$IFS"
    IFS='.'
    for segment in $val; do
        if is_java_keyword "$segment"; then
            IFS="$OLD_IFS"
            echo "Error: Invalid $label '$val'. Segment '$segment' is a reserved Java keyword." >&2
            exit 1
        fi
    done
    IFS="$OLD_IFS"
}

validate_dot_identifier "--group" "$NEW_GROUP"
validate_dot_identifier "--package" "$NEW_PACKAGE"

if ! printf '%s' "$NEW_NAME" | grep -Eq '^[a-z][a-z0-9-]*$'; then
    echo "Error: Invalid --name '$NEW_NAME'. Use lowercase letters, digits, and hyphens." >&2
    exit 1
fi

if ! printf '%s' "$NEW_APP_CLASS" | grep -Eq '^[A-Z][a-zA-Z0-9]*$'; then
    echo "Error: Invalid --app-class '$NEW_APP_CLASS'. Must be PascalCase starting with an uppercase letter." >&2
    exit 1
fi

SCRIPT_DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
ROOT_DIR="$(CDPATH= cd -- "$SCRIPT_DIR/.." && pwd)"
cd "$ROOT_DIR"

OLD_PACKAGE="one.eone.app"
OLD_PACKAGE_PATH="one/eone/app"
OLD_GROUP="one.eone"
OLD_NAME="spring-boot-basecamp"
OLD_APP_CLASS="BasecampApplication"

NEW_PACKAGE_PATH="$(printf '%s' "$NEW_PACKAGE" | tr '.' '/')"

sed_inplace() {
    expr="$1"
    target_file="$2"
    if [ "$(uname -s)" = "Darwin" ]; then
        sed -i '' -e "$expr" "$target_file"
    else
        sed -i -e "$expr" "$target_file"
    fi
}

relocate_source_root() {
    src_root="$1"
    old_dir="$src_root/$OLD_PACKAGE_PATH"
    new_dir="$src_root/$NEW_PACKAGE_PATH"

    if [ ! -d "$old_dir" ] || [ "$old_dir" = "$new_dir" ]; then
        return 0
    fi

    staging_dir="$src_root/.init_project_staging_$$"
    mkdir -p "$staging_dir"
    cp -R "$old_dir/." "$staging_dir/"
    rm -rf "$old_dir"

    # Prune empty ancestor directories left under src_root
    parent_dir="$(dirname "$old_dir")"
    while [ "$parent_dir" != "$src_root" ] && [ -d "$parent_dir" ]; do
        if [ -z "$(ls -A "$parent_dir")" ]; then
            rmdir "$parent_dir"
            parent_dir="$(dirname "$parent_dir")"
        else
            break
        fi
    done

    mkdir -p "$new_dir"
    cp -R "$staging_dir/." "$new_dir/"
    rm -rf "$staging_dir"
}

echo "[1/4] Relocating Java source & test package directories to '$NEW_PACKAGE_PATH'..."
relocate_source_root "src/main/java"
relocate_source_root "src/test/java"

if [ -f "src/main/java/$NEW_PACKAGE_PATH/${OLD_APP_CLASS}.java" ] && [ "$OLD_APP_CLASS" != "$NEW_APP_CLASS" ]; then
    mv "src/main/java/$NEW_PACKAGE_PATH/${OLD_APP_CLASS}.java" \
       "src/main/java/$NEW_PACKAGE_PATH/${NEW_APP_CLASS}.java"
fi

if [ -f "src/test/java/$NEW_PACKAGE_PATH/${OLD_APP_CLASS}Tests.java" ] && [ "$OLD_APP_CLASS" != "$NEW_APP_CLASS" ]; then
    mv "src/test/java/$NEW_PACKAGE_PATH/${OLD_APP_CLASS}Tests.java" \
       "src/test/java/$NEW_PACKAGE_PATH/${NEW_APP_CLASS}Tests.java"
fi

echo "[2/4] Updating Gradle group & project name..."
if [ -f "build.gradle.kts" ]; then
    sed_inplace "s|group = \"$OLD_GROUP\"|group = \"$NEW_GROUP\"|g" "build.gradle.kts"
fi
if [ -f "settings.gradle.kts" ]; then
    sed_inplace "s|rootProject.name = \"$OLD_NAME\"|rootProject.name = \"$NEW_NAME\"|g" "settings.gradle.kts"
fi

echo "[3/4] Replacing package, application class, and container identifiers..."
replace_identifiers_in_file() {
    f="$1"
    [ -f "$f" ] || return 0
    sed_inplace "s|$OLD_PACKAGE|$NEW_PACKAGE|g" "$f"
    sed_inplace "s|$OLD_PACKAGE_PATH|$NEW_PACKAGE_PATH|g" "$f"
    sed_inplace "s|$OLD_APP_CLASS|$NEW_APP_CLASS|g" "$f"
    sed_inplace "s|$OLD_NAME|$NEW_NAME|g" "$f"
}

for target in \
    build.gradle.kts \
    settings.gradle.kts \
    compose.yaml \
    README.md \
    AGENTS.md \
    .github/workflows/ci.yml \
    .agents/skills/init-template/SKILL.md \
    .agents/skills/add-domain/SKILL.md \
    .agents/skills/test-strategy/SKILL.md
do
    replace_identifiers_in_file "$target"
done

find src -type f \( -name "*.java" -o -name "*.kt" -o -name "*.yml" -o -name "*.yaml" -o -name "*.xml" -o -name "*.properties" \) | while IFS= read -r file; do
    replace_identifiers_in_file "$file"
done

echo "[4/4] Project initialization complete!"
echo "  - Group      : $NEW_GROUP"
echo "  - Package    : $NEW_PACKAGE"
echo "  - Name       : $NEW_NAME"
echo "  - Main Class : $NEW_APP_CLASS"
echo "Run './gradlew clean check' to verify the initialized project."
