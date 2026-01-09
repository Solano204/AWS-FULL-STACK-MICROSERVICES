package com.myorg;

import software.amazon.awscdk.Stack;
import software.amazon.awscdk.StackProps;
import software.amazon.awscdk.services.ec2.Vpc;
import software.amazon.awscdk.services.ec2.VpcProps;
import software.constructs.Construct;

public class VpcStack extends Stack {
    private final Vpc vpc;

    public VpcStack(final Construct scope, final String id, final StackProps props) {
        super(scope, id, props);

        // CRITICAL MONEY-SAVING CHANGE: Set natGateways to 0
        // This single change saves  approximately $65/month!
        //
        // Why this is expensive , don't change it:
        // - Each NAT Gateway costs $0.045 per hour
        // - With maxAzs=2, you get 2 NAT Gateways (one per Availability Zone)
        // - Cost calculation: 2 NATs × $0.045/hr × 24hrs × 30 days = ~$65/month
        //
        // IMPORTANT: For production,  SHOULD use NAT Gateways for security.
        // But for learning/free tier, this is way too expensive.
        this.vpc = new Vpc(this, "Vpc", VpcProps.builder()
                .vpcName("ECommerceVPC")
                .maxAzs(2)
                // CHANGED: Uncommented natGateways(0) to avoid $65/month charge
                // In production: Use natGateways(1) or natGateways(2) for high availability
                // For learning: Use natGateways(0) and put apps in public subnets
                .natGateways(0)  // <--- UNCOMMENTED! This saves $65/month
                .build());

        // Note about the change:
        // With natGateways(0):
        // -  VPC will create only public subnets (no private subnets)
        // -  Fargate containers will need public IPs (we set assignPublicIp=true)
        // - This is less secure but perfectly fine for learning
        // - All internet traffic goes directly out through Internet Gateway (free)
    }

    public Vpc getVpc() {
        return vpc;
    }
}