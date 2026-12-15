# Adds the components of hand-written CycloneDX fragments to an SBOM, as direct dependencies of its main component,
# and sets Skymatic GmbH, the publisher of the release artifacts, as supplier and as creator of the SBOM.
#
# The dependency graph from Maven is declared complete. For the fragments' components, it is declared unknown
# what they depend on or contain.
#
# Components without a manufacturer get the URL of their website, if they have one, as manufacturer.
# All licences are marked as concluded, i.e. as the licences under which the components are distributed.
#
# The file properties of BSI TR-03183-2 (bsi:component:executable, :archive, :structured and :filename) are set for the main component,
# derived from the filename of the release artifact, and for jars from Maven, unless a component already has them.
# Fragments set them for their components themselves.
#
# Jars from Maven without a download link get links to the jar and its sources on Maven Central.
#
# The SHA-512 hashes of the shipped files, i.e. of the release artifact and of all jars in it, are read from the output of
# sha512sum (or shasum -a 512). The release artifact gets its hash, and every component whose filename appears in it gets
# the hash of the shipped file, replacing its hashes from Maven if the file was changed after the build, e.g. by code signing.
# The replaced hashes move to the download link, as they describe the downloaded file.
# Shipped jars that no component describes abort the merge.
#
# Usage: jq -s --arg uuid <random UUID> --arg filename <filename of the release artifact> --rawfile sha512sums <sha512sum output> \
#   -f merge-sbom.jq <sbom> <fragment>...
#
# In fragments, ${NAME} in any string is replaced by the value of the environment variable NAME.
# A fragment property "merge:drop-purl-prefix" removes the SBOM's components whose purl starts with its value,
# for components the fragment describes in the form they are actually shipped in.

def expand_env:
  walk(if type == "string" then gsub("\\$\\{(?<name>[A-Za-z0-9_]+)\\}"; $ENV[.name] // error("environment variable \(.name) is not set")) else . end);

def add_manufacturer:
  if .manufacturer == null then (first(.externalReferences[]? | select(.type == "website") | .url) as $url | .manufacturer = {"url": [$url]}) // . else . end;

def conclude_licenses:
  if .licenses then .licenses |= map(if .license then .license.acknowledgement = "concluded" else .acknowledgement = "concluded" end) else . end;

def set_file_properties($executable; $archive; $structured; $file):
  .properties = [.properties[]? | select(.name | startswith("bsi:component:") | not)] + [
    {"name": "bsi:component:executable", "value": $executable},
    {"name": "bsi:component:archive", "value": $archive},
    {"name": "bsi:component:structured", "value": $structured},
    {"name": "bsi:component:filename", "value": $file}
  ];

def add_artifact_properties:
  if $filename | test("\\.(exe|AppImage)$") then set_file_properties("executable"; "archive"; "structured"; $filename)
  elif $filename | test("\\.(msi|dmg)$") then set_file_properties("non-executable"; "archive"; "structured"; $filename)
  else error("unknown type of release artifact \($filename)") end;

# jars are shipped as copied by the maven-dependency-plugin, named <artifactId>-<version>[-<classifier>].jar; null for other components
def jar_filename:
  (first(.purl // "" | capture("^pkg:maven/[^/]+/(?<artifact>[^@]+)@(?<version>[^?#]+)(\\?(?<qualifiers>[^#]*))?$")) // null) as $purl
  | ([$purl.qualifiers // "" | split("&")[] | select(. != "") | split("=") | {(.[0]): .[1]}] | add // {}) as $qualifiers
  | if $purl != null and ($qualifiers.type // "jar") == "jar"
    then "\($purl.artifact)-\($purl.version)\(if $qualifiers.classifier then "-" + $qualifiers.classifier else "" end).jar"
    else null end;

# artifacts on Maven Central without sources jar
def without_sources:
  "com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava"; # empty jar, its classes are part of guava

# jars from Maven are downloaded from Maven Central, which also hosts their sources, except for -SNAPSHOT versions
def add_maven_links:
  (first(.purl // "" | capture("^pkg:maven/(?<group>[^/]+)/(?<artifact>[^@]+)@(?<version>[^?#]+)")) // null) as $purl
  | jar_filename as $file
  | if $file == null or ($purl.version // "" | endswith("-SNAPSHOT")) or any(.externalReferences[]?; .type == "distribution") then .
    else "https://repo.maven.apache.org/maven2/\($purl.group | gsub("\\."; "/"))/\($purl.artifact)/\($purl.version)" as $dir
      | .externalReferences += [
          {"type": "distribution", "url": "\($dir)/\($file)"}
        ] + if "\($purl.group):\($purl.artifact):\($purl.version)" | IN(without_sources) then [] else [
          {"type": "source-distribution", "url": "\($dir)/\($purl.artifact)-\($purl.version)-sources.jar"}
        ] end
    end;

def add_jar_properties:
  jar_filename as $file
  | if $file != null and (any(.properties[]?; .name == "bsi:component:executable") | not)
    then set_file_properties("executable"; "archive"; "structured"; $file)
    else . end;

def filename: first(.properties[]? | select(.name == "bsi:component:filename") | .value) // null;

def set_shipped_hash($sha512):
  (filename as $file | if $file == null then null else $sha512[$file] end) as $hash
  | if $hash == null or any(.hashes[]?; .alg == "SHA-512" and .content == $hash) then .
    else (.hashes // []) as $original
      | .hashes = [{"alg": "SHA-512", "content": $hash}]
      | .externalReferences = [.externalReferences[]? | if .type == "distribution" and .hashes == null and $original != [] then .hashes = $original else . end]
    end;

.[0] as $sbom
| [.[1:][] | expand_env] as $fragments
| [$fragments[].components[]] as $added
| [$fragments[].properties[]? | select(.name == "merge:drop-purl-prefix") | .value] as $prefixes
| [$sbom.components[] | select((.purl // "") as $purl | any($prefixes[]; . as $prefix | $purl | startswith($prefix))) | .["bom-ref"]] as $dropped
| ($sbom.metadata.component["bom-ref"]) as $root
| [$sha512sums | split("\n")[] | rtrimstr("\r") | select(. != "")
    | first(capture("^(?<hash>[0-9a-f]{128}) [ *](?<path>.+)$")) // error("unexpected line in sha512sums: \(.)")
    | {"name": (.path | sub(".*/"; "")), "hash": .hash}] as $shipped
| ($shipped | group_by(.name) | map(if (map(.hash) | unique | length) > 1 then error("different shipped files named \(.[0].name)") else {(.[0].name): .[0].hash} end) | add // {}) as $sha512
| $sbom
| .serialNumber = "urn:uuid:" + ($uuid | gsub("\\s"; "") | ascii_downcase)
| .metadata.timestamp = (now | todate)
| .metadata.supplier = {"name": "Skymatic GmbH", "url": ["https://skymatic.de"]}
| .metadata.manufacturer = {"name": "Skymatic GmbH", "url": ["https://skymatic.de"]}
| .metadata.component.publisher = "Skymatic GmbH"
| .components = [.components[] | select(.["bom-ref"] | IN($dropped[]) | not)] + $added
| .metadata.component |= (add_manufacturer | conclude_licenses | add_artifact_properties | .hashes = [{"alg": "SHA-512", "content": ($sha512[$filename] // error("no SHA-512 of \($filename) in sha512sums"))}])
| .components |= map(add_manufacturer | conclude_licenses | add_jar_properties | add_maven_links | set_shipped_hash($sha512))
| ([.components[] | filename] + [$sbom.metadata.component | jar_filename]) as $described_files
| [$shipped[].name | select(endswith(".jar")) | select(IN($described_files[]) | not)] as $undescribed
| if $undescribed != [] then error("shipped jars not described by the SBOM: \($undescribed | join(", "))") else . end
| .dependencies = [.dependencies[] | select(.ref | IN($dropped[]) | not) | .dependsOn = ((.dependsOn // []) - $dropped) | if .ref == $root then .dependsOn += [$added[]["bom-ref"]] else . end]
| [.dependencies[].ref] as $described
| .dependencies += [.components[]["bom-ref"] | select(IN($described[]) | not) | {"ref": ., "dependsOn": []}]
| ([$sbom.compositions[]? | select(.aggregate == "unknown") | .dependencies[]] + [$added[]["bom-ref"]]) as $unknown
| .compositions = [
    {"aggregate": "complete", "dependencies": ([$root, .components[]["bom-ref"]] - $unknown)},
    {"aggregate": "unknown", "dependencies": $unknown}
  ]
| [.components[]["bom-ref"]] as $refs
| if ($refs | length) != ($refs | unique | length) then error("duplicate bom-ref in merged SBOM") else . end
| if any(.dependencies[] | .ref, .dependsOn[]; IN($refs[], $root) | not) then error("dependency on unknown bom-ref in merged SBOM") else . end
