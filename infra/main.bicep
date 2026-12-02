targetScope = 'resourceGroup'

param apiLocation string = 'southeastasia'
param staticLocation string = 'eastasia'
param environmentName string = 'prod'
param containerEnvironmentName string = 'cae-techpath-prod'
param containerAppName string = 'ca-techpath-api'
param staticWebAppName string = 'swa-techpath-prod'
param owner string
param deployApi bool = false
param image string = ''
param cpu string = '0.5'
param memory string = '1Gi'
@minValue(0)
param minReplicas int = 0
@minValue(1)
param maxReplicas int = 1
param frontendOrigin string = ''
param geminiModel string = 'gemini-3.5-flash-lite'
param groqModel string = 'openai/gpt-oss-120b'

@secure()
param dbUrl string = ''
@secure()
param dbUsername string = ''
@secure()
param dbPassword string = ''
@secure()
param dbCaCert string = ''
@secure()
param jwtSecret string = ''
@secure()
param groqApiKey string = ''
@secure()
param geminiApiKey string = ''

var tags = {
  project: 'techpath'
  environment: environmentName
  owner: owner
}
var liveProbe = '/actuator/health/liveness'
var readyProbe = '/actuator/health/readiness'

resource website 'Microsoft.Web/staticSites@2024-11-01' = {
  name: staticWebAppName
  location: staticLocation
  tags: tags
  sku: {
    name: 'Free'
    tier: 'Free'
  }
  properties: {
    stagingEnvironmentPolicy: 'Disabled'
  }
}

resource apiEnvironment 'Microsoft.App/managedEnvironments@2025-01-01' = if (deployApi) {
  name: containerEnvironmentName
  location: apiLocation
  tags: tags
  properties: {
    appLogsConfiguration: {
      // Logs are routed only when diagnostic settings are configured.
      destination: 'azure-monitor'
    }
    workloadProfiles: [
      {
        name: 'Consumption'
        workloadProfileType: 'Consumption'
      }
    ]
  }
}

resource api 'Microsoft.App/containerApps@2025-01-01' = if (deployApi) {
  name: containerAppName
  location: apiLocation
  tags: tags
  properties: {
    environmentId: apiEnvironment!.id
    workloadProfileName: 'Consumption'
    configuration: {
      activeRevisionsMode: 'Single'
      maxInactiveRevisions: 5
      ingress: {
        external: true
        allowInsecure: false
        targetPort: 8080
        transport: 'auto'
      }
      secrets: concat([
        { name: 'db-url', value: dbUrl }
        { name: 'db-username', value: dbUsername }
        { name: 'db-password', value: dbPassword }
        { name: 'db-ca-cert', value: dbCaCert }
        { name: 'jwt-secret', value: jwtSecret }
        { name: 'groq-api-key', value: groqApiKey }
      ], empty(geminiApiKey) ? [] : [
        { name: 'gemini-api-key', value: geminiApiKey }
      ])
    }
    template: {
      terminationGracePeriodSeconds: 30
      containers: [
        {
          name: 'api'
          image: image
          resources: {
            cpu: json(cpu)
            memory: memory
          }
          env: concat([
            { name: 'SPRING_PROFILES_ACTIVE', value: 'prod' }
            { name: 'CORS_ALLOWED_ORIGIN', value: empty(frontendOrigin) ? 'https://${website.properties.defaultHostname}' : frontendOrigin }
            { name: 'GEMINI_MODEL', value: geminiModel }
            { name: 'GROQ_MODEL', value: groqModel }
            { name: 'DB_URL', secretRef: 'db-url' }
            { name: 'DB_USERNAME', secretRef: 'db-username' }
            { name: 'DB_PASSWORD', secretRef: 'db-password' }
            { name: 'JWT_SECRET', secretRef: 'jwt-secret' }
            { name: 'GROQ_API_KEY', secretRef: 'groq-api-key' }
          ], empty(geminiApiKey) ? [] : [
            { name: 'GEMINI_API_KEY', secretRef: 'gemini-api-key' }
          ])
          volumeMounts: [
            { volumeName: 'db-ca', mountPath: '/etc/techpath-db-ca' }
          ]
          probes: [
            {
              type: 'Startup'
              httpGet: { path: liveProbe, port: 8080, scheme: 'HTTP' }
              periodSeconds: 5
              failureThreshold: 24
            }
            {
              type: 'Liveness'
              httpGet: { path: liveProbe, port: 8080, scheme: 'HTTP' }
              periodSeconds: 15
              failureThreshold: 3
            }
            {
              type: 'Readiness'
              httpGet: { path: readyProbe, port: 8080, scheme: 'HTTP' }
              periodSeconds: 10
              timeoutSeconds: 6
              failureThreshold: 3
            }
          ]
        }
      ]
      volumes: [
        {
          name: 'db-ca'
          storageType: 'Secret'
          secrets: [
            { secretRef: 'db-ca-cert', path: 'supabase-ca.crt' }
          ]
        }
      ]
      scale: {
        minReplicas: minReplicas
        maxReplicas: maxReplicas
        cooldownPeriod: 120
        rules: [
          {
            name: 'http'
            http: {
              metadata: {
                concurrentRequests: '10'
              }
            }
          }
        ]
      }
    }
  }
}

output webOrigin string = 'https://${website.properties.defaultHostname}'
output apiOrigin string = deployApi ? 'https://${api!.properties.configuration.ingress!.fqdn}' : ''
