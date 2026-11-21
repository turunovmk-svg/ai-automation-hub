declare module 'cloudflare:workers' {
  export class WorkflowEntrypoint<Env = any, Payload = any> {
    async run(
      event: WorkflowEvent<Payload>,
      step: WorkflowStep
    ): Promise<unknown>
  }

  export interface WorkflowEvent<Payload = any> {
    instanceId: string
    payload: Payload
  }

  export interface WorkflowStep {
    do<T = unknown>(
      name: string,
      handler: () => T | Promise<T>
    ): Promise<T>
    do<T = unknown>(
      name: string,
      options: {
        retries?: {
          limit: number
          delay: string
          backoff: 'exponential' | 'linear' | 'fixed'
        }
        timeout?: string
      },
      handler: () => T | Promise<T>
    ): Promise<T>
  }

  export type Workflow<Payload = any> = {
    create(payload: Payload): Promise<{ id: string }>
    get(instanceId: string): Promise<{ status: string } | null>
  }
}
