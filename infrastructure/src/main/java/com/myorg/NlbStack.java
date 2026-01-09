package com.myorg;

import software.amazon.awscdk.Stack;
import software.amazon.awscdk.StackProps;
import software.amazon.awscdk.services.apigateway.VpcLink;
import software.amazon.awscdk.services.apigateway.VpcLinkProps;
import software.amazon.awscdk.services.ec2.Vpc;
import software.amazon.awscdk.services.elasticloadbalancingv2.ApplicationLoadBalancer;
import software.amazon.awscdk.services.elasticloadbalancingv2.ApplicationLoadBalancerProps;
import software.amazon.awscdk.services.elasticloadbalancingv2.NetworkLoadBalancer;
import software.amazon.awscdk.services.elasticloadbalancingv2.NetworkLoadBalancerProps;
import software.constructs.Construct;

import java.util.Collections;

public class NlbStack extends Stack {
    // ================================================
    // FREE TIER: These will be NULL to save $16/month
    // ================================================
    private final VpcLink vpcLink; // Will be null in free tier
    private final NetworkLoadBalancer networkLoadBalancer; // Will be null in free tier
    // ================================================
    private final ApplicationLoadBalancer applicationLoadBalancer;

    public NlbStack(final Construct scope, final String id,
                    final StackProps props, NlbStackProps nlbStackProps) {
        super(scope, id, props);

        // ================================================
        // FREE TIER: COMMENT OUT ENTIRE NLB BLOCK
        // ================================================
        /*
        this.networkLoadBalancer = new NetworkLoadBalancer(this, "Nlb",
                NetworkLoadBalancerProps.builder()
                        .loadBalancerName("ECommerceNlb")
                        .internetFacing(false)
                        .vpc(nlbStackProps.vpc())
                        .build());

        this.vpcLink = new VpcLink(this, "VpcLink",
                VpcLinkProps.builder()
                        .targets(Collections.singletonList(this.networkLoadBalancer))
                        .build());
        */
        // For free tier: set to null
        this.networkLoadBalancer = null;
        this.vpcLink = null;

        this.applicationLoadBalancer = new ApplicationLoadBalancer(this, "Alb",
                ApplicationLoadBalancerProps.builder()
                        .loadBalancerName("ECommerceAlb")
                        // ================================================
                        // FREE TIER: MUST BE TRUE (for API Gateway access)
                        // ================================================
                        .internetFacing(true) // <--- UNCOMMENT FOR FREE TIER
                        // ================================================
                        // PRODUCTION: Comment out for private ALB
                        // ================================================
                        //.internetFacing(false) // <--- COMMENT OUT FOR FREE TIER
                        .vpc(nlbStackProps.vpc())
                        .build()
        );
    }

    // ================================================
    // FREE TIER: These return null
    // ================================================
    public VpcLink getVpcLink() {
        return vpcLink; // Returns null in free tier
    }

    public NetworkLoadBalancer getNetworkLoadBalancer() {
        return networkLoadBalancer;
    }
    // ================================================

    public ApplicationLoadBalancer getApplicationLoadBalancer() {
        return applicationLoadBalancer;
    }
}

record NlbStackProps(
        Vpc vpc
){}