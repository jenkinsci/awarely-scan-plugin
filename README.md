# Awarely Scan for Jenkins

Awarely Scan collects software inventory on Jenkins agents. It can save an SBOM with a build, check components against Awarely Monitor or sync an inventory source for reports and configured alerts.

[Latest Jenkins-hosted release](https://github.com/jenkinsci/awarely-scan-plugin/releases/latest) · [Jenkins Plugin Site](https://plugins.jenkins.io/awarely-scan/) · [Release verification](docs/releases.md)

This branch pins CLI `v0.18.0` for Linux amd64 and arm64. Large inventory support requires an enabled Monitor organization. See [transfer limits and build gates](docs/how-to.md#large-inventories) or [limite și verificări](docs/how-to.ro.md#inventare-mari). Check the installed plugin version before using these limits.

Check reports support CVE, GHSA and standalone EUVD identifiers. Jenkins shows how many components have version matches and how many have product hints only. [Read the counts](docs/how-to.md#4-check-cves-and-set-a-build-policy) · [Cum interpretezi raportul](docs/how-to.ro.md).

## Quick start — sync a Linux agent

1. **Install or update.** In **Manage Jenkins → Plugins**, find **Awarely Scan** under **Available plugins** for a new installation or **Updates** for an existing one. Refresh the Update Center if needed. Let active builds finish, restart Jenkins when prompted and confirm the version under **Installed plugins**. The example below uses the **Pipeline** plugin.
2. **Create one source per machine.** In **Monitor → Settings → Assets → Scanner & automatic sync**, choose **New source**, enter the application, source label and environment, select **Sync only**, then download the configuration. In the Jenkins folder that owns the job, add the JSON as a **Secret file** with ID `awarely-host-sync`.
3. **Approve the job and agent.** In **Manage Jenkins → System → Awarely Scan**, enter the exact full job name in each of the credential, sync and host-inventory lists. Add the exact Linux node name to **Trusted agents** and the HTTPS origin from the configuration’s `apiUrl` to **Allowed Monitor API origins**. On a fresh agent, enable **Allow verified tool downloads** or prepare the verified CLI cache. The controller needs access to the CLI release, and the agent needs HTTPS access to Monitor.
4. **Sync and verify.** Run the Jenkinsfile below with your node name and credential ID. In Monitor, reopen **Settings → Assets → Scanner & automatic sync → Scanner-managed sources**. Find your source, check its sync time and compare **Running kernel at last sync** with `uname -r` on that agent. The field appears for sources that report it.

## Ghid rapid — sincronizarea unui agent Linux

1. **Instalare sau actualizare.** În **Manage Jenkins → Plugins**, caută **Awarely Scan** în **Available plugins** la prima instalare sau în **Updates** dacă îl ai deja. Reîmprospătează catalogul dacă este nevoie. Lasă joburile active să termine, repornește Jenkins când ți se cere și verifică versiunea în **Installed plugins**. Exemplul de mai jos folosește pluginul **Pipeline**.
2. **Creează câte o sursă pentru fiecare mașină.** În **Monitor → Setări → Active → Scanner și sincronizare automată**, alege **Sursă nouă**, completează aplicația, numele sursei și mediul, apoi alege **Doar sincronizare (sync)**. Descarcă fișierul JSON și adaugă-l în folderul jobului din Jenkins ca **Secret file**, cu ID-ul `awarely-host-sync`.
3. **Autorizează jobul și agentul.** În **Manage Jenkins → System → Awarely Scan**, trece numele complet al jobului în cele trei liste pentru credențiale, sincronizare și inventarierea gazdei. Adaugă numele exact al nodului în **Trusted agents** și originea HTTPS din `apiUrl` în **Allowed Monitor API origins**. Pentru un agent nou, activează **Allow verified tool downloads** sau pregătește cache-ul verificat al CLI-ului. Controlerul descarcă CLI-ul, iar agentul se conectează la Monitor prin HTTPS.
4. **Sincronizează și verifică.** Rulează exemplul de mai jos cu numele nodului și ID-ul ales pentru fișierul secret. În Monitor, deschide **Scanner și sincronizare automată → Surse gestionate de scanner** și găsește sursa. Verifică ora și compară **Kernel activ la ultima sincronizare** cu rezultatul comenzii `uname -r` pe acel agent. Câmpul apare pentru sursele care îl raportează.

### Jenkinsfile

```groovy
node('inventory-linux-01') {
    awarelyScan collector: 'linux',
        mode: 'sync',
        allPackages: true,
        credentialsId: 'awarely-host-sync'
}
```

[Full English walkthrough](docs/how-to.md) · [Ghid complet în română](docs/how-to.ro.md) · [Security boundaries](SECURITY.md) · [Pinned CLI version and checksums](src/main/resources/io/jenkins/plugins/awarely/tools.properties)

[![Jenkins CI](https://ci.jenkins.io/job/Plugins/job/awarely-scan-plugin/job/main/badge/icon)](https://ci.jenkins.io/job/Plugins/job/awarely-scan-plugin/job/main/)
[![Jenkins Security Scan](https://github.com/jenkinsci/awarely-scan-plugin/actions/workflows/jenkins-security-scan.yml/badge.svg)](https://github.com/jenkinsci/awarely-scan-plugin/actions/workflows/jenkins-security-scan.yml)

## Supported workflows

| Collector | Input in the build workspace | Collection |
| --- | --- | --- |
| `npm` | Directory with an npm lockfile | Native manifest collection |
| `npm-syft` | Built/installed Node.js directory | Managed Syft |
| `python` | Directory with requirements.txt | Native, partial inventory |
| `python-syft` | Directory containing an installed virtual environment | Managed Syft |
| `java` | Built Java artifacts and their dependencies | Managed Syft |
| `other` | NuGet, Go, Composer, RubyGems or Cargo application files | Managed Syft; NuGet/Go CVE checks supported; other ecosystems unevaluated |
| `linux` | The Linux Jenkins agent | Focused packages, or all installed packages |
| `import` | An external CycloneDX application SBOM | Validated application-package import |
| `existing` | A previously generated Awarely inventory | Reuse without rescanning |

Actions are `local` (default), `check` and `sync`. Linux collection inventories the **agent**, not a container image or production server. See the CLI [coverage contract](https://github.com/awarelyeu/awarely-sbom-scanner/blob/main/docs/coverage.md).

## Configure and understand a build

- Run `preflightOnly: true` in a staging job to check the agent, paths, approvals and credential format without scanning or contacting Monitor. Turn it off for the real scan; it does not disable other job steps.
- Choose `policyResult: 'FAILURE'` to stop the step when severity/incomplete policy trips, or retain the compatible `UNSTABLE` default. Reports are preserved.
- Open **Awarely Scan → Changes since the previous build** for component and observed CVE-match differences. Incompatible or incomplete evidence is explained, never presented as confirmed remediation.

The [walkthrough](docs/how-to.md) includes copyable Pipeline examples and field-by-field guidance. Help is also available next to fields in Freestyle and the Pipeline Snippet Generator. Pipeline is supported through Jenkins' SimpleBuildStep bridge; an active scan is nonresumable across a controller restart. See the walkthrough for restart recovery and the separate controller/agent network requirements.

## Build from source

Use JDK 21 and Maven with the Jenkins baseline declared in `pom.xml`:

```sh
mvn -B -ntp verify
```

The output is `target/awarely-scan.hpi`. Development tool manifests deliberately fail closed until release archive and executable digests have been authenticated. Do not replace pins with arbitrary downloads or bypass verification.

Jenkins-hosted releases use the Jenkins Incrementals/CD version scheme. A local development build is a snapshot, not a replacement for the published release. See [contributing](CONTRIBUTING.md) and [release verification](docs/releases.md).
