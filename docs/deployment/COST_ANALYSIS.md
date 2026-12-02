# Recurring costs

Azure Container Apps Consumption includes 180,000 vCPU-seconds, 360,000 GiB-seconds, and two million external requests per subscription per month. At 0.5 vCPU and 1 GiB, both compute allowances cover 100 billable replica-hours. Replica startup and the time spent running before scale-down count toward this estimate. The infrastructure starts with a two-minute cooldown, one maximum replica, and zero minimum replicas.

| Illustrative month | External API requests | Billable running time | Estimated core infrastructure |
| --- | ---: | ---: | --- |
| No traffic after release | 0 | 0 h | USD 0 |
| Low portfolio traffic | 500 | 10 h | USD 0 |
| Moderate traffic | 10,000 | 75 h | USD 0 |
| Above the free compute grant | 50,000 | 150 h | About USD 2.70 compute at the illustrative rates below |

The example uses USD 0.000024 per vCPU-second and USD 0.000003 per GiB-second. Fifty excess replica-hours use 90,000 vCPU-seconds and 180,000 GiB-seconds above the grant. This is a planning estimate. Verify the actual Southeast Asia meters and subscription currency before launch. Traffic often arrives in short bursts that can consume more replica time per request.

The estimates assume the subscription's free allowance is otherwise unused, and the deployment stays within the other providers' limits. Static Web Apps Free includes 100 GB monthly bandwidth at subscription scope, 500 MB total storage per application, 250 MB per environment, and two custom domains. Supabase Free includes 500 MB database size and 5 GB uncached egress, and may pause after a week of inactivity. Gemini and Groq free quotas can rate-limit reports. An assessment that falls back can make one request to each provider. Azure outbound data, public scan traffic, GitHub runner minutes, and unplanned logging can change total cost.

The template uses one Consumption profile and omits persistent log ingestion. Use platform metrics and on-demand logs. Start with a USD 3 monthly budget or the local-currency equivalent, actual thresholds at 50%, 80%, and 100%, and a forecast threshold at 100%. Alerts send notifications and **do not act as a spending cap**. An Azure Free Trial subscription stops serving when the trial expires unless the owner separately upgrades the subscription.

- [Container Apps billing](https://learn.microsoft.com/azure/container-apps/billing)
- [Container Apps pricing](https://azure.microsoft.com/en-us/pricing/details/container-apps/)
- [Microsoft example rates](https://techcommunity.microsoft.com/blog/appsonazureblog/understanding-idle-usage-in-azure-container-apps/4419197)
- [Static Web Apps quotas](https://learn.microsoft.com/azure/static-web-apps/quotas)
- [Supabase pricing](https://supabase.com/pricing)
- [Azure budget alerts](https://learn.microsoft.com/azure/cost-management-billing/costs/tutorial-acm-create-budgets)
- [Azure Free Trial expiration](https://learn.microsoft.com/azure/cost-management-billing/manage/subscription-disabled)
