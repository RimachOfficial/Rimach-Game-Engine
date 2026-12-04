# Sourced by the scripts in the repository root.
# Java separates classpath entries with ';' on Windows and ':' elsewhere
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) CLASSPATH_SEP=";" ;;
    *)                    CLASSPATH_SEP=":" ;;
esac
