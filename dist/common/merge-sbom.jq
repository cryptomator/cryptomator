# Adds the components of hand-written CycloneDX fragments to an SBOM, as direct dependencies of its main component,
# and sets Skymatic GmbH, the publisher of the release artifacts, as supplier and as creator of the SBOM.
#
# The dependency graph from Maven is declared complete. For the fragments' components, it is declared unknown
# what they depend on or contain.
#
# Components without a manufacturer get the URL of their website, if they have one, as manufacturer.
#
# Usage: jq -s --arg uuid <random UUID> -f merge-sbom.jq <sbom> <fragment>...
#
# In fragments, ${NAME} in any string is replaced by the value of the environment variable NAME.
# A fragment property "merge:drop-purl-prefix" removes the SBOM's components whose purl starts with its value,
# for components the fragment describes in the form they are actually shipped in.

def expand_env:
  walk(if type == "string" then gsub("\\$\\{(?<name>[A-Za-z0-9_]+)\\}"; $ENV[.name] // error("environment variable \(.name) is not set")) else . end);

def add_manufacturer:
  if .manufacturer == null then (first(.externalReferences[]? | select(.type == "website") | .url) as $url | .manufacturer = {"url": [$url]}) // . else . end;

.[0] as $sbom
| [.[1:][] | expand_env] as $fragments
| [$fragments[].components[]] as $added
| [$fragments[].properties[]? | select(.name == "merge:drop-purl-prefix") | .value] as $prefixes
| [$sbom.components[] | select((.purl // "") as $purl | any($prefixes[]; . as $prefix | $purl | startswith($prefix))) | .["bom-ref"]] as $dropped
| ($sbom.metadata.component["bom-ref"]) as $root
| $sbom
| .serialNumber = "urn:uuid:" + ($uuid | gsub("\\s"; "") | ascii_downcase)
| .metadata.timestamp = (now | todate)
| .metadata.supplier = {"name": "Skymatic GmbH", "url": ["https://skymatic.de"]}
| .metadata.manufacturer = {"name": "Skymatic GmbH", "url": ["https://skymatic.de"]}
| .metadata.component.publisher = "Skymatic GmbH"
| .components = [.components[] | select(.["bom-ref"] | IN($dropped[]) | not)] + $added
| .metadata.component |= add_manufacturer
| .components |= map(add_manufacturer)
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
