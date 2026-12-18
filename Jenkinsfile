@Library('nstut-ci') _

// The canonical multibranch main job consumes the same reviewed central
// project contract as owner PR verification. No release credentials are
// available here. The protected broker independently binds the checked-out
// control SHA to the allocator's exact numbered main receipt.
properties([disableConcurrentBuilds(), buildDiscarder(logRotator(numToKeepStr: '12', daysToKeepStr: '14'))])
timestamps {
    timeout(time: 8, unit: 'HOURS') {
        def verification
        boolean extended = false
        node('ci-role-general && ci-os-linux && ci-elastic-native-gradle') {
            nstutNativeAdmission()
            deleteDir()
            try {
                stage('Exact reviewed source and central control') {
                    if (env.JOB_NAME != 'UpperMoon0-main/Create-Tiers/main' ||
                        env.CHANGE_ID || env.BRANCH_NAME != 'main') {
                        error('Reviewed canonical Create Tiers main only')
                    }
                    def source = checkout(scm)
                    env.SOURCE_SHA = source.GIT_COMMIT
                    if (!(env.SOURCE_SHA ==~ /[a-f0-9]{40}/)) { error('Missing exact main source') }
                    env.CI_TEMP = pwd(tmp: true)
                    sh 'mkdir -p "$CI_TEMP"'
                    env.CI_CONTRACT = sh(returnStdout: true,
                        script: 'mktemp -d "$CI_TEMP/create-tiers-contract-XXXXXX"').trim()
                    dir('central-control') {
                        deleteDir()
                        def control = checkout([
                            $class: 'GitSCM',
                            branches: [[name: '*/main']],
                            userRemoteConfigs: [[url: 'https://github.com/UpperMoon0/NsTut-CICD.git',
                                credentialsId: 'readonly-mod-app-central-library-1353850365',
                                refspec: '+refs/heads/main:refs/remotes/origin/main']],
                            extensions: [[$class: 'CloneOption', honorRefspec: true, noTags: true, timeout: 20]]
                        ])
                        env.CONTROL_SHA = control.GIT_COMMIT
                        if (!(env.CONTROL_SHA ==~ /[a-f0-9]{40}/)) { error('Missing exact central control') }
                        def resourceRoot = 'jenkins/minecraft-mods/create-tiers/'
                        for (file in ['verify_create_tiers.py','scenarios.py','verify_forge_artifact.py',
                                      'client_acceptance.py','forge_production_acceptance.py','capture_x11.py','create_tiers_bundle.py',
                                      'world_receipts.py','verify_forge_artifact_032.py','graphics_installation.py','graphics_platform.py']) {
                            writeFile file: env.CI_CONTRACT + '/' + file,
                                text: readFile(resourceRoot + file)
                        }
                        writeFile file: env.CI_CONTRACT + '/cleanup.py',
                            text: readFile('jenkins/library/resources/cleanup_fixture_java.py')
                        writeFile file: env.CI_CONTRACT + '/minecraft_ci_graphics.py',
                            text: readFile('jenkins/library/resources/minecraft-mods/graphics_adapter.py')
                        writeFile file: env.CI_CONTRACT + '/media_gpu.py',
                            text: readFile('jenkins/migration/media_gpu.py')
                        verification = load(resourceRoot + 'verification.groovy')
                        deleteDir()
                    }
                    sh 'test "$(git rev-parse HEAD)" = "$SOURCE_SHA"'
                }
                extended = verification.usesExtendedAcceptance()
                verification.prepareDistributed()
            } finally {
                if (env.CI_CONTRACT && env.CI_TEMP && env.CI_CONTRACT.startsWith(env.CI_TEMP + '/create-tiers-contract-')) {
                    dir(env.CI_CONTRACT) { deleteDir() }
                }
                cleanWs(deleteDirs: true, disableDeferredWipeout: true)
            }
        }
        verification.runDistributed(true, extended)
    }
}
