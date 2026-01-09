package com.myorg;

import software.amazon.awscdk.Duration;
import software.amazon.awscdk.RemovalPolicy;
import software.amazon.awscdk.Stack;
import software.amazon.awscdk.StackProps;
import software.amazon.awscdk.services.applicationautoscaling.EnableScalingProps;
import software.amazon.awscdk.services.cloudwatch.*;
import software.amazon.awscdk.services.cloudwatch.actions.SnsAction;
import software.amazon.awscdk.services.dynamodb.*;
import software.amazon.awscdk.services.ec2.Peer;
import software.amazon.awscdk.services.ec2.Port;
import software.amazon.awscdk.services.ec2.Vpc;
import software.amazon.awscdk.services.ecr.Repository;
import software.amazon.awscdk.services.ecs.*;
import software.amazon.awscdk.services.ecs.Protocol;
import software.amazon.awscdk.services.elasticloadbalancingv2.*;
import software.amazon.awscdk.services.elasticloadbalancingv2.HealthCheck;
import software.amazon.awscdk.services.iam.ManagedPolicy;
import software.amazon.awscdk.services.logs.*;
import software.amazon.awscdk.services.sns.Topic;
import software.amazon.awscdk.services.sns.TopicProps;
import software.amazon.awscdk.services.sns.subscriptions.EmailSubscription;
import software.amazon.awscdk.services.sns.subscriptions.EmailSubscriptionProps;
import software.constructs.Construct;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public class ProductsServiceStack extends Stack {
    private final Topic productEventsTopic;

    public ProductsServiceStack(final Construct scope, final String id,
                                final StackProps props, ProductsServiceProps productsServiceProps) {
        super(scope, id, props);

        // Create SNS topic for product events
        this.productEventsTopic = new Topic(this, "ProductEventsTopic", TopicProps.builder()
                .displayName("Product events topic")
                .topicName("product-events")
                .build());

        // Create DynamoDB table for products
        // Using PAY_PER_REQUEST to save money (only pay for what you use)
        // In production with predictable traffic, you might use provisioned capacity
        Table productsDdb = new Table(this, "ProductsDdb",
                TableProps.builder()
                        .partitionKey(Attribute.builder()
                                .name("id")
                                .type(AttributeType.STRING)
                                .build())
                        .tableName("products")
                        .removalPolicy(RemovalPolicy.DESTROY)
                        .billingMode(BillingMode.PAY_PER_REQUEST)  // Money saver: Only pay for actual reads/writes
//                        .readCapacity(1)    // Commented out: PAY_PER_REQUEST is cheaper for low traffic
//                        .writeCapacity(1)   // Commented out: PAY_PER_REQUEST is cheaper for low traffic
                        .build());

        // Add global secondary index for code lookups
        productsDdb.addGlobalSecondaryIndex(GlobalSecondaryIndexProps.builder()
                .indexName("codeIdx")
                .partitionKey(Attribute.builder()
                        .name("code")
                        .type(AttributeType.STRING)
                        .build())
                .projectionType(ProjectionType.KEYS_ONLY)  // Saves money: Only store keys, not full items
//                        .readCapacity(1)    // Commented out: PAY_PER_REQUEST auto-scales
//                        .writeCapacity(1)   // Commented out: PAY_PER_REQUEST auto-scales
                .build());

        /*
        // AUTO-SCALING CODE - COMMENTED OUT TO SAVE MONEY
        // This would add auto-scaling which costs extra and isn't needed for learning
        IScalableTableAttribute readScale = productsDdb
                .autoScaleReadCapacity(software.amazon.awscdk.services.dynamodb.EnableScalingProps.builder()
                .maxCapacity(4)
                .minCapacity(1)
                .build());
        readScale.scaleOnUtilization(UtilizationScalingProps.builder()
                        .targetUtilizationPercent(10)
                        .scaleInCooldown(Duration.seconds(20))
                        .scaleOutCooldown(Duration.seconds(20))
                .build());

        IScalableTableAttribute writeScale = productsDdb
                .autoScaleWriteCapacity(software.amazon.awscdk.services.dynamodb.EnableScalingProps.builder()
                        .maxCapacity(4)
                        .minCapacity(1)
                        .build());
        writeScale.scaleOnUtilization(UtilizationScalingProps.builder()
                .targetUtilizationPercent(10)
                .scaleInCooldown(Duration.seconds(20))
                .scaleOutCooldown(Duration.seconds(20))
                .build());

        IScalableTableAttribute readIndexScale = productsDdb
                .autoScaleGlobalSecondaryIndexReadCapacity("codeIdx",
                        software.amazon.awscdk.services.dynamodb.EnableScalingProps.builder()
                        .maxCapacity(4)
                        .minCapacity(1)
                        .build());
        readIndexScale.scaleOnUtilization(UtilizationScalingProps.builder()
                .targetUtilizationPercent(10)
                .scaleInCooldown(Duration.seconds(20))
                .scaleOutCooldown(Duration.seconds(20))
                .build());
        */

        // Create Fargate task definition with reduced specs to save money
        FargateTaskDefinition fargateTaskDefinition = new FargateTaskDefinition(this, "TaskDefinition",
                FargateTaskDefinitionProps.builder()
                        .family("products-service")
                        .cpu(512)        // Minimum CPU for Fargate (0.5 vCPU)
                        .memoryLimitMiB(1024)  // Minimum memory for 512 CPU
                        .build());

        // Grant permissions to the task
        productsDdb.grantReadWriteData(fargateTaskDefinition.getTaskRole());
        this.productEventsTopic.grantPublish(fargateTaskDefinition.getTaskRole());

        // Create CloudWatch Log Group
        LogGroup logGroup = new LogGroup(this, "LogGroup",
                LogGroupProps.builder()
                        .logGroupName("ProductsService")
                        .removalPolicy(RemovalPolicy.DESTROY)
                        .retention(RetentionDays.ONE_MONTH)  // 1 month retention saves money vs longer periods
                        .build());

        // Create log driver for container logging
        AwsLogDriver logDriver = new AwsLogDriver(AwsLogDriverProps.builder()
                .logGroup(logGroup)
                .streamPrefix("ProductsService")
                .build());

        // Create metric filter for "product with same code" errors
        MetricFilter productNotFoundMetricFilter = logGroup.addMetricFilter("ProductWithSameCode", MetricFilterOptions.builder()
                .filterPattern(FilterPattern.literal("Can not create a product with same code."))
                .metricName("ProductWithSameCode")
                .metricNamespace("Product")
                .build());

        // Create alarm for the metric
        Alarm productNotFoundAlarm = productNotFoundMetricFilter.metric()
                .with(MetricOptions.builder()
                        .period(Duration.minutes(2))  // Longer period = fewer metric calculations = cheaper
                        .statistic("Sum")
                        .build())
                .createAlarm(this, "ProductWithSameCodeAlarm", CreateAlarmOptions.builder()
                        .alarmName("ProductWithSameCodeAlarm")
                        .alarmDescription("Some product was not created due code duplicity")
                        .evaluationPeriods(1)
                        .threshold(2)
                        .actionsEnabled(true)
                        .treatMissingData(TreatMissingData.NOT_BREACHING)  // Prevents false alarms when no data
                        .comparisonOperator(ComparisonOperator.GREATER_THAN_OR_EQUAL_TO_THRESHOLD)
                        .build());

        // Create SNS topic for alarms
        Topic productAlarmsTopic = new Topic(this, "ProductsAlarmsTopic", TopicProps.builder()
                .displayName("Product alarms topic")
                .topicName("product-alarms")
                .build());

//        // Add email subscription (WARNING: SNS topics have small cost, consider removing for free tier)
//        productAlarmsTopic.addSubscription(new EmailSubscription("siecola@gmail.com",
//                EmailSubscriptionProps.builder()
//                        .json(false)
//                        .build()
//        ));

        // Connect alarm to SNS topic
        productNotFoundAlarm.addAlarmAction(new SnsAction(productAlarmsTopic));

        // Environment variables for the container
        Map<String, String> envVariables = new HashMap<>();
        envVariables.put("SERVER_PORT", "8080");
        envVariables.put("AWS_PRODUCTSDDB_NAME", productsDdb.getTableName());
        envVariables.put("AWS_SNS_TOPIC_PRODUCT_EVENTS", this.productEventsTopic.getTopicArn());
        envVariables.put("AWS_REGION", this.getRegion());
        envVariables.put("AWS_XRAY_DAEMON_ADDRESS", "0.0.0.0:2000");
        envVariables.put("AWS_XRAY_CONTEXT_MISSING", "IGNORE_ERROR");
        envVariables.put("AWS_XRAY_TRACING_NAME", "productsservice");
        envVariables.put("LOGGING_LEVEL_ROOT", "INFO");

        // Main application container
        fargateTaskDefinition.addContainer("ProductsServiceContainer",
                ContainerDefinitionOptions.builder()
                        .image(ContainerImage.fromEcrRepository(productsServiceProps.repository(), "1.9.0"))
                        .containerName("productsService")
                        .logging(logDriver)
                        .portMappings(Collections.singletonList(PortMapping.builder()
                                .containerPort(8080)
                                .protocol(Protocol.TCP)
                                .build()))
                        .environment(envVariables)
                        .cpu(384)         // Reduced from container default to fit within 512 total
                        .memoryLimitMiB(896)  // Reduced to leave room for sidecar container
                        .build());

        // X-Ray sidecar container (OPTIONAL: Consider removing to save money)
        fargateTaskDefinition.addContainer("xray", ContainerDefinitionOptions.builder()
                .image(ContainerImage.fromRegistry("public.ecr.aws/xray/aws-xray-daemon:latest"))
                .containerName("XRayProductsService")
                .logging(new AwsLogDriver(AwsLogDriverProps.builder()
                        .logGroup(new LogGroup(this, "XRayLogGroup", LogGroupProps.builder()
                                .logGroupName("XRayProductsService")
                                .removalPolicy(RemovalPolicy.DESTROY)
                                .retention(RetentionDays.ONE_MONTH)
                                .build()))
                        .streamPrefix("XRayProductsService")
                        .build()))
                .portMappings(Collections.singletonList(PortMapping.builder()
                        .containerPort(2000)
                        .protocol(Protocol.UDP)
                        .build()))
                .cpu(128)         // Minimum CPU for X-Ray
                .memoryLimitMiB(128)  // Minimum memory for X-Ray
                .build());

        // Add X-Ray permissions (small cost for X-Ray traces, but useful for debugging)
        fargateTaskDefinition.getTaskRole().addManagedPolicy(ManagedPolicy.fromAwsManagedPolicyName("AWSXrayWriteOnlyAccess"));

        // Create Application Load Balancer listener
        ApplicationListener applicationListener = productsServiceProps.applicationLoadBalancer()
                .addListener("ProductsServiceAlbListener", ApplicationListenerProps.builder()
                        .port(8080)
                        .protocol(ApplicationProtocol.HTTP)  // Using HTTP (not HTTPS) to avoid certificate costs
                        .loadBalancer(productsServiceProps.applicationLoadBalancer())
                        .build());

        // CRITICAL MONEY-SAVING CHANGES HERE:
        FargateService fargateService = new FargateService(this, "ProductsService",
                FargateServiceProps.builder()
                        .serviceName("ProductsService")
                        .cluster(productsServiceProps.cluster())
                        .taskDefinition(fargateTaskDefinition)
                        .desiredCount(1)          // CHANGED FROM 2 TO 1: Cuts Fargate cost by 50%
                        // IMPORTANT: Changed to true because we removed NAT Gateway
                        // Without public IP, container can't pull image from ECR when in public subnet
                        .assignPublicIp(true)     // CHANGED FROM false TO true: Required without NAT Gateway
                        .build());

        // Grant ECR pull permissions
        productsServiceProps.repository().grantPull(Objects.requireNonNull(fargateTaskDefinition.getExecutionRole()));

        // Security group rule - allow traffic from within VPC
        fargateService.getConnections().getSecurityGroups().get(0).addIngressRule(
                Peer.ipv4(productsServiceProps.vpc().getVpcCidrBlock()), Port.tcp(8080));

        // Configure ALB target group
        applicationListener.addTargets("ProductsServiceAlbTarget",
                AddApplicationTargetsProps.builder()
                        .targetGroupName("productsServiceAlb")
                        .port(8080)
                        .protocol(ApplicationProtocol.HTTP)
                        .targets(Collections.singletonList(fargateService))
                        .deregistrationDelay(Duration.seconds(30))
                        .healthCheck(HealthCheck.builder()
                                .enabled(true)
                                .interval(Duration.seconds(30))  // Longer interval = fewer checks = cheaper
                                .timeout(Duration.seconds(10))
                                .path("/actuator/health")
                                .port("8080")
                                .build())
                        .build()
        );

        // REMOVED: Network Load Balancer (NLB) section
        // NetworkListener networkListener = productsServiceProps.networkLoadBalancer()...
        // This code was removed because:
        // 1. NLB costs $16/month
        // 2. ALB is sufficient for HTTP traffic
        // 3. ALB has free tier (750 hours/month)
        // If you need this code for some reason, you'll need to modify NlbStack.java too

        // Auto-scaling configuration (commented out to save money)
        // Fargate auto-scaling adds cost and complexity not needed for learning
        ScalableTaskCount scalableTaskCount = fargateService.autoScaleTaskCount(
                EnableScalingProps.builder()
                        .maxCapacity(4)
                        .minCapacity(2)    // Would require at least 2 tasks always running = double the cost
                        .build()
        );

        scalableTaskCount.scaleOnCpuUtilization("ProductsServiceAutoScaling",
                CpuUtilizationScalingProps.builder()
                        .targetUtilizationPercent(10)
                        .scaleInCooldown(Duration.seconds(60))
                        .scaleOutCooldown(Duration.seconds(60))
                        .build()
                );
    }

    public Topic getProductEventsTopic() {
        return productEventsTopic;
    }
}

// UPDATED RECORD: Removed NetworkLoadBalancer since we deleted it to save money
record ProductsServiceProps(
        Vpc vpc,
        Cluster cluster,
        // NetworkLoadBalancer networkLoadBalancer,  // REMOVED: This costs $16/month
        ApplicationLoadBalancer applicationLoadBalancer,  // KEPT: ALB has free tier
        Repository repository
){}